package cn.pottercoding.utils;

import cn.pottercoding.model.RagRef;
import com.alibaba.fastjson.JSONObject;
import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.common.DataType;
import io.milvus.v2.common.IndexParam;
import io.milvus.v2.service.collection.request.AddFieldReq;
import io.milvus.v2.service.collection.request.CreateCollectionReq;
import io.milvus.v2.service.collection.request.DescribeCollectionReq;
import io.milvus.v2.service.collection.request.DropCollectionReq;
import io.milvus.v2.service.collection.request.GetLoadStateReq;
import io.milvus.v2.service.collection.request.HasCollectionReq;
import io.milvus.v2.service.collection.request.LoadCollectionReq;
import io.milvus.v2.service.collection.response.DescribeCollectionResp;
import io.milvus.v2.service.vector.request.DeleteReq;
import io.milvus.v2.service.vector.request.InsertReq;
import io.milvus.v2.service.vector.request.SearchReq;
import io.milvus.v2.service.vector.response.DeleteResp;
import io.milvus.v2.service.vector.response.SearchResp;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Milvus 资源管理与检索。
 * <p>
 * 多知识库下"一个知识库 = 一个集合"，因此本类<b>不持有</b>某个固定的集合名，
 * 所有方法都由调用方传入 {@code collectionName}；集合的就绪状态与字段缓存在进程内维护。
 * <p>
 * 命名约定见 {@link #collectionNameOf(String)}：集合名由知识库 ID 派生，创建后不可变。
 */
@Component
public class MilvusUtil {

    /**
     * 文本内容字段
     */
    public static final String FIELD_ID = "id";

    /**
     * 文本内容字段
     */
    public static final String FIELD_TEXT = "text";

    /**
     * 来源文件名（仅展示用）
     */
    public static final String FIELD_SOURCE = "source";

    /**
     * 文档 ID（= rag_document.id），删除与溯源的主键；旧集合可能没有该字段
     */
    public static final String FIELD_DOC_ID = "doc_id";

    /**
     * 分块序号
     */
    public static final String FIELD_CHUNK_INDEX = "chunk_index";

    /**
     * 向量字段
     */
    public static final String FIELD_VECTOR = "vector";

    /**
     * 集合缺少这些字段就无法安全写入：text 与 vector 是检索的最小依赖
     */
    private static final Set<String> REQUIRED_FIELDS = Set.of(FIELD_ID, FIELD_TEXT, FIELD_VECTOR);

    /**
     * 旧版集合（只有 id / text / source / vector）的字段集合
     */
    private static final Set<String> LEGACY_FIELDS = Set.of(FIELD_ID, FIELD_TEXT, FIELD_SOURCE, FIELD_VECTOR);

    @Value("${milvus.uri}")
    private String uri;

    @Value("${milvus.token}")
    private String token;

    /**
     * 新建集合时的默认向量维度（真实取值由知识库登记表提供）
     */
    @Value("${milvus.vector-dim:1024}")
    private int defaultVectorDim;

    /**
     * 单个集合每次检索的候选片段数量
     */
    @Value("${milvus.search-top-k:5}")
    private int searchTopK;

    /**
     * 相似度阈值（COSINE，越大越相似）；低于该值的片段不计入引用，设为 0 表示不过滤
     */
    @Value("${milvus.search-score-threshold:0.5}")
    private double searchScoreThreshold;

    private MilvusClientV2 milvusClient;

    /**
     * 已确认存在且已加载的集合，避免每次请求都走 hasCollection / load 的 RPC。
     * 用 Map 而非 Set 是为了让 computeIfAbsent 承担"同一集合只 prepare 一次"的并发控制。
     */
    private final Map<String, Boolean> readyCollections = new ConcurrentHashMap<>();

    /**
     * 集合的字段名缓存，用于兼容旧 schema（没有 doc_id / chunk_index 时退化为按文件名删除）
     */
    private final Map<String, Set<String>> collectionFields = new ConcurrentHashMap<>();

    /**
     * 知识库 ID 转 Milvus 集合名：只保留字母数字，保证集合名合法且创建后稳定
     */
    public static String collectionNameOf(String kbId) {
        return "kb_" + kbId.replace("-", "").toLowerCase(Locale.ROOT);
    }

    /**
     * 初始化客户端并做一次连通性探测；集合按需创建，不在启动时全量 ensure
     */
    @PostConstruct
    public void init() {
        try {
            milvusClient = new MilvusClientV2(ConnectConfig.builder()
                    .uri(uri)
                    .token(token)
                    .build());
            // 探针集合名固定且不存在，只为触发一次 RPC，尽早暴露连接问题
            milvusClient.hasCollection(HasCollectionReq.builder()
                    .collectionName("__rag_health_probe__")
                    .build());
        } catch (Exception e) {
            throw new IllegalStateException("无法连接 Milvus（uri=" + uri
                    + "）。请先在仓库根目录执行 docker compose up -d 启动向量库，"
                    + "或检查 .env 中的 MILVUS_URI / MILVUS_TOKEN。原始错误：" + e.getMessage(), e);
        }
    }

    /**
     * 确保集合存在、schema 可用且处于已加载状态（结果缓存，只做一次）。
     * <p>
     * 已存在的集合不会自动重建：schema 不兼容时抛异常交由人工确认，避免误删整个知识库。
     */
    public void ensureCollection(String collectionName, int vectorDim) {
        readyCollections.computeIfAbsent(collectionName, name -> {
            prepareCollection(name, vectorDim > 0 ? vectorDim : defaultVectorDim);
            return Boolean.TRUE;
        });
    }

    /**
     * 集合是否已就绪（仅供测试与诊断）
     */
    public boolean isReady(String collectionName) {
        return readyCollections.containsKey(collectionName);
    }

    private void prepareCollection(String collectionName, int vectorDim) {
        Boolean exists = milvusClient.hasCollection(HasCollectionReq.builder()
                .collectionName(collectionName)
                .build());

        if (!Boolean.TRUE.equals(exists)) {
            createCollection(collectionName, vectorDim);
            return;
        }

        DescribeCollectionResp desc = milvusClient.describeCollection(DescribeCollectionReq.builder()
                .collectionName(collectionName)
                .build());
        Set<String> fields = new HashSet<>(desc.getFieldNames());
        if (!fields.containsAll(REQUIRED_FIELDS)) {
            throw new IllegalStateException("Milvus 集合 " + collectionName + " 的 schema 缺少必要字段 "
                    + REQUIRED_FIELDS + "（实际：" + fields + "）。为避免误删知识库数据，应用不会自动重建；"
                    + "请确认后手动删除该集合（或在 Attu 中重建），再重新上传文档。");
        }
        if (!fields.contains(FIELD_DOC_ID)) {
            log("集合 " + collectionName + " 为旧版 schema（无 doc_id 字段），删除文档时将退化为按文件名匹配");
        }
        collectionFields.put(collectionName, fields);
        milvusClient.loadCollection(LoadCollectionReq.builder()
                .collectionName(collectionName)
                .build());
        log("collection already exists, ensure loaded: " + collectionName);
    }

    /**
     * 创建向量集合（一个知识库一张表）
     */
    private void createCollection(String collectionName, int vectorDim) {
        log("creating collection: " + collectionName + " (dim=" + vectorDim + ")");

        CreateCollectionReq.CollectionSchema schema = milvusClient.createSchema();

        schema.addField(AddFieldReq.builder()
                .fieldName(FIELD_ID)
                .dataType(DataType.Int64)
                .isPrimaryKey(true)
                .autoID(true)
                .build());

        schema.addField(AddFieldReq.builder()
                .fieldName(FIELD_TEXT)
                .dataType(DataType.VarChar)
                .maxLength(2000)
                .build());

        // 文档 ID：删除、溯源都以它为准，不再依赖文件名
        schema.addField(AddFieldReq.builder()
                .fieldName(FIELD_DOC_ID)
                .dataType(DataType.VarChar)
                .maxLength(64)
                .build());

        // 分块序号：便于调试召回顺序与相邻块拼接
        schema.addField(AddFieldReq.builder()
                .fieldName(FIELD_CHUNK_INDEX)
                .dataType(DataType.Int32)
                .build());

        // 来源文件名，仅展示用
        schema.addField(AddFieldReq.builder()
                .fieldName(FIELD_SOURCE)
                .dataType(DataType.VarChar)
                .maxLength(512)
                .build());

        schema.addField(AddFieldReq.builder()
                .fieldName(FIELD_VECTOR)
                .dataType(DataType.FloatVector)
                .dimension(vectorDim)
                .build());

        IndexParam indexParamForVectorField = IndexParam.builder()
                .fieldName(FIELD_VECTOR)
                .indexType(IndexParam.IndexType.AUTOINDEX)
                .metricType(IndexParam.MetricType.COSINE)
                .build();

        List<IndexParam> indexParams = new ArrayList<>();
        indexParams.add(indexParamForVectorField);

        milvusClient.createCollection(CreateCollectionReq.builder()
                .collectionName(collectionName)
                .collectionSchema(schema)
                .indexParams(indexParams)
                .build());

        Boolean loaded = milvusClient.getLoadState(GetLoadStateReq.builder()
                .collectionName(collectionName)
                .build());
        log("load state after create: " + loaded);

        collectionFields.put(collectionName,
                Set.of(FIELD_ID, FIELD_TEXT, FIELD_DOC_ID, FIELD_CHUNK_INDEX, FIELD_SOURCE, FIELD_VECTOR));
    }

    /**
     * 取集合的字段集合；未 prepare 过的集合按旧版 schema 处理（保守：不写未知字段）
     */
    private Set<String> fieldsOf(String collectionName) {
        return collectionFields.getOrDefault(collectionName, LEGACY_FIELDS);
    }

    private static void log(String message) {
        System.out.println("[Milvus] " + message);
    }

    /**
     * 批量插入文本 + 向量（一次请求写入整篇文档的所有分块）。
     *
     * @param collectionName 知识库对应的集合
     * @param texts          文本分块
     * @param vectors        与 texts 一一对应的向量
     * @param docId          文档 ID（rag_document.id）
     * @param source         来源文件名，仅展示用
     */
    public void insertBatch(String collectionName, List<String> texts, List<List<Float>> vectors,
                            String docId, String source) {
        if (texts == null || texts.isEmpty()) {
            return;
        }
        if (vectors == null || vectors.size() != texts.size()) {
            throw new IllegalArgumentException("文本分块数量与向量数量不一致：texts="
                    + (texts == null ? 0 : texts.size())
                    + "，vectors=" + (vectors == null ? 0 : vectors.size()));
        }

        Set<String> fields = fieldsOf(collectionName);
        boolean hasDocId = fields.contains(FIELD_DOC_ID);
        boolean hasChunkIndex = fields.contains(FIELD_CHUNK_INDEX);

        List<JSONObject> data = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i++) {
            JSONObject row = new JSONObject();
            row.put(FIELD_TEXT, texts.get(i));
            row.put(FIELD_VECTOR, vectors.get(i));
            row.put(FIELD_SOURCE, source);
            if (hasDocId) {
                row.put(FIELD_DOC_ID, docId);
            }
            if (hasChunkIndex) {
                row.put(FIELD_CHUNK_INDEX, i);
            }
            data.add(row);
        }

        milvusClient.insert(InsertReq.builder()
                .collectionName(collectionName)
                .data(data)
                .build());
    }

    /**
     * 删除一篇文档的全部分块。
     * 新 schema 按 doc_id 精确删除；旧 schema 退化为按 source（文件名）删除。
     *
     * @return 删除的行数
     */
    public long deleteDocument(String collectionName, String docId, String source) {
        String filter;
        if (fieldsOf(collectionName).contains(FIELD_DOC_ID) && docId != null && !docId.isBlank()) {
            filter = FIELD_DOC_ID + " == \"" + escapeFilterValue(docId) + "\"";
        } else if (source != null && !source.isBlank()) {
            filter = FIELD_SOURCE + " == \"" + escapeFilterValue(source) + "\"";
        } else {
            return 0L;
        }
        DeleteResp resp = milvusClient.delete(DeleteReq.builder()
                .collectionName(collectionName)
                .filter(filter)
                .build());
        return resp.getDeleteCnt();
    }

    /**
     * 清空集合中的所有数据
     *
     * @return 删除的行数
     */
    public long deleteAll(String collectionName) {
        DeleteResp resp = milvusClient.delete(DeleteReq.builder()
                .collectionName(collectionName)
                .filter(FIELD_ID + " >= 0")
                .build());
        return resp.getDeleteCnt();
    }

    /**
     * 删除集合（删除知识库时调用，不可恢复）
     */
    public void dropCollection(String collectionName) {
        Boolean exists = milvusClient.hasCollection(HasCollectionReq.builder()
                .collectionName(collectionName)
                .build());
        if (Boolean.TRUE.equals(exists)) {
            milvusClient.dropCollection(DropCollectionReq.builder()
                    .collectionName(collectionName)
                    .build());
            log("dropped collection: " + collectionName);
        }
        readyCollections.remove(collectionName);
        collectionFields.remove(collectionName);
    }

    /**
     * 转义 Milvus 过滤表达式中的字符串字面量
     */
    private String escapeFilterValue(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    /**
     * 相似度检索：返回 topK 内、相似度不低于阈值的片段（按相似度降序）。
     * topK 与阈值见 application.yml 的 milvus.search-top-k / milvus.search-score-threshold。
     */
    public List<RagRef> search(String collectionName, List<Float> queryVector) {
        if (searchTopK <= 0) {
            return List.of();
        }

        // 旧版集合没有 doc_id 字段，outputFields 里带上一个不存在的字段会导致检索报错
        List<String> outputFields = fieldsOf(collectionName).contains(FIELD_DOC_ID)
                ? List.of(FIELD_TEXT, FIELD_SOURCE, FIELD_DOC_ID)
                : List.of(FIELD_TEXT, FIELD_SOURCE);

        SearchReq searchReq = SearchReq.builder()
                .collectionName(collectionName)
                .data(List.of(queryVector))
                .annsField(FIELD_VECTOR)
                .topK(searchTopK)
                .outputFields(outputFields)
                .build();

        SearchResp searchResp = milvusClient.search(searchReq);

        List<RagRef> refs = new ArrayList<>();
        for (List<SearchResp.SearchResult> results : searchResp.getSearchResults()) {
            for (SearchResp.SearchResult result : results) {
                // COSINE 下 Milvus 的 distance 即余弦相似度（越大越相似）
                float score = result.getDistance() == null ? 0f : result.getDistance();
                if (score < searchScoreThreshold) {
                    continue;
                }
                Object text = result.getEntity().get(FIELD_TEXT);
                if (text == null || text.toString().isBlank()) {
                    continue;
                }
                Object source = result.getEntity().get(FIELD_SOURCE);
                refs.add(new RagRef(
                        source == null ? "" : source.toString(),
                        score,
                        text.toString()));
            }
        }
        refs.sort(Comparator.comparingDouble(RagRef::score).reversed());
        return refs;
    }
}
