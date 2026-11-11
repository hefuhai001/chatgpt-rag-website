package cn.pottercoding.utils;

import com.alibaba.fastjson.JSONObject;
import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.common.DataType;
import io.milvus.v2.common.IndexParam;
import io.milvus.v2.service.collection.request.AddFieldReq;
import io.milvus.v2.service.collection.request.CreateCollectionReq;
import io.milvus.v2.service.collection.request.DescribeCollectionReq;
import io.milvus.v2.service.collection.request.GetLoadStateReq;
import io.milvus.v2.service.collection.request.HasCollectionReq;
import io.milvus.v2.service.collection.request.LoadCollectionReq;
import io.milvus.v2.service.collection.response.DescribeCollectionResp;
import io.milvus.v2.service.vector.request.DeleteReq;
import io.milvus.v2.service.vector.request.InsertReq;
import io.milvus.v2.service.vector.request.SearchReq;
import io.milvus.v2.service.vector.response.DeleteResp;
import io.milvus.v2.service.vector.response.SearchResp;
import cn.pottercoding.model.RagRef;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

@Component
public class MilvusUtil {
    @Value("${milvus.uri}")
    private String uri;

    @Value("${milvus.token}")
    private String token;

    @Value("${milvus.collection-name}")
    private String collectionName;

    @Value("${milvus.vector-dim}")
    private int vectorDim;

    /**
     * 每次问答检索的候选片段数量
     */
    @Value("${milvus.search-top-k:5}")
    private int searchTopK;

    /**
     * 相似度阈值（COSINE，越大越相似）；低于该值的片段不计入引用，设为 0 表示不过滤
     */
    @Value("${milvus.search-score-threshold:0.5}")
    private double searchScoreThreshold;

    /**
     * 文档来源（文件名）字段名，用于按文档删除
     */
    public static final String SOURCE_FIELD = "source";

    private MilvusClientV2 milvusClient;

    /**
     * 初始化 Milvus 客户端
     */
    @PostConstruct
    public void init() {
        ConnectConfig connectConfig = ConnectConfig.builder()
                .uri(uri)
                .token(token)
                .build();

        try {
            milvusClient = new MilvusClientV2(connectConfig);
            ensureCollection();
        } catch (IllegalStateException e) {
            // schema 不兼容等需要人工介入的情况：原样抛出，保留可执行的提示
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("无法连接 Milvus（uri=" + uri
                    + "）。请先在仓库根目录执行 docker compose up -d 启动向量库，或检查 .env 中的 MILVUS_URI / MILVUS_TOKEN。"
                    + "原始错误：" + e.getMessage(), e);
        }
    }

    /**
     * 确保集合存在、schema 正确且处于已加载状态：
     * 1. 不存在  -> 创建
     * 2. 存在但缺少 source 字段（旧版 schema）-> 抛出异常，由人工确认后再重建
     * 3. 存在且 schema 正确 -> 直接加载
     * <p>
     * 注意：这里不会自动 drop 集合。删表会清空整个知识库，属于不可恢复操作，
     * 必须由人工执行（见 docs/ARCHITECTURE.md 的"集合重建"说明）。
     */
    private void ensureCollection() {
        Boolean exists = milvusClient.hasCollection(HasCollectionReq.builder()
                .collectionName(collectionName)
                .build());

        if (!Boolean.TRUE.equals(exists)) {
            log("creating collection: " + collectionName);
            createCollection();
            return;
        }

        DescribeCollectionResp desc = milvusClient.describeCollection(DescribeCollectionReq.builder()
                .collectionName(collectionName)
                .build());
        List<String> fieldNames = desc.getFieldNames();

        if (fieldNames == null || !fieldNames.contains(SOURCE_FIELD)) {
            throw new IllegalStateException("Milvus 集合 " + collectionName + " 的 schema 缺少字段 '"
                    + SOURCE_FIELD + "'（旧版本结构）。为避免误删知识库数据，应用不会自动重建；"
                    + "请确认后手动删除该集合（或迁移数据），再重新启动应用。");
        }

        log("collection already exists, ensure loaded: " + collectionName);
        milvusClient.loadCollection(LoadCollectionReq.builder()
                .collectionName(collectionName)
                .build());
    }

    private static void log(String message) {
        System.out.println("[Milvus] " + message);
    }

    /**
     * 创建向量集合（表）
     */
    private void createCollection() {
        // 3. Create a collection in customized setup mode

        // 3.1 Create schema
        CreateCollectionReq.CollectionSchema schema = milvusClient.createSchema();

        // 3.2 Add fields to schema
        // 字段1：ID（主键）
        schema.addField(AddFieldReq.builder()
                .fieldName("id")
                .dataType(DataType.Int64)
                .isPrimaryKey(true)
                .autoID(true)
                .build());

        // 字段2：文本内容
        schema.addField(AddFieldReq.builder()
                .fieldName("text")
                .dataType(DataType.VarChar)
                .maxLength(2000)
                .build());

        // 字段3：来源文件名（用于按文档管理/删除）
        schema.addField(AddFieldReq.builder()
                .fieldName(SOURCE_FIELD)
                .dataType(DataType.VarChar)
                .maxLength(512)
                .build());

        // 字段4：向量
        schema.addField(AddFieldReq.builder()
                .fieldName("vector")
                .dataType(DataType.FloatVector)
                .dimension(vectorDim)
                .build());

        // 3.3 Prepare index parameters（主键字段无需手动创建索引，Milvus会自动处理）
        IndexParam indexParamForVectorField = IndexParam.builder()
                .fieldName("vector")
                .indexType(IndexParam.IndexType.AUTOINDEX)
                .metricType(IndexParam.MetricType.COSINE)
                .build();

        List<IndexParam> indexParams = new ArrayList<>();
        indexParams.add(indexParamForVectorField);


        // 3.4 Create a collection with schema and index parameters
        CreateCollectionReq customizedSetupReq = CreateCollectionReq.builder()
                .collectionName(collectionName)
                .collectionSchema(schema)
                .indexParams(indexParams)
                .build();

        milvusClient.createCollection(customizedSetupReq);

        // 3.5 Get load state of the collection
        GetLoadStateReq customSetupLoadStateReq1 = GetLoadStateReq.builder()
                .collectionName(collectionName)
                .build();

        Boolean loaded = milvusClient.getLoadState(customSetupLoadStateReq1);
        log("load state after create: " + loaded);
    }

    /**
     * 批量插入文本+向量到 Milvus（一次请求写入整篇文档的所有分块）。
     *
     * @param texts   文本分块
     * @param vectors 与 texts 一一对应的向量
     * @param source  来源文件名，用于后续按文档删除
     */
    public void insertBatch(List<String> texts, List<List<Float>> vectors, String source) {
        if (texts == null || texts.isEmpty()) {
            return;
        }
        if (vectors == null || vectors.size() != texts.size()) {
            throw new IllegalArgumentException("文本分块数量与向量数量不一致：texts="
                    + (texts == null ? 0 : texts.size())
                    + "，vectors=" + (vectors == null ? 0 : vectors.size()));
        }

        List<JSONObject> data = new ArrayList<>(texts.size());
        for (int i = 0; i < texts.size(); i++) {
            JSONObject row = new JSONObject();
            row.put("text", texts.get(i));
            row.put("vector", vectors.get(i));
            row.put(SOURCE_FIELD, source);
            data.add(row);
        }

        milvusClient.insert(InsertReq.builder()
                .collectionName(collectionName)
                .data(data)
                .build());
    }

    /**
     * 按来源文件名删除该文档的所有分块
     *
     * @return 删除的行数
     */
    public long deleteBySource(String source) {
        DeleteResp resp = milvusClient.delete(DeleteReq.builder()
                .collectionName(collectionName)
                .filter(SOURCE_FIELD + " == \"" + escapeFilterValue(source) + "\"")
                .build());
        return resp.getDeleteCnt();
    }

    /**
     * 清空集合中的所有数据
     *
     * @return 删除的行数
     */
    public long deleteAll() {
        DeleteResp resp = milvusClient.delete(DeleteReq.builder()
                .collectionName(collectionName)
                .filter("id >= 0")
                .build());
        return resp.getDeleteCnt();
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
    public List<RagRef> searchSimilarChunks(List<Float> queryVector) {
        if (searchTopK <= 0) {
            return List.of();
        }

        SearchReq searchReq = SearchReq.builder()
                .collectionName(collectionName)
                .data(Collections.singletonList(queryVector))
                .annsField("vector")
                .topK(searchTopK)
                .outputFields(List.of("text", SOURCE_FIELD))
                .build();

        SearchResp searchResp = milvusClient.search(searchReq);

        List<RagRef> refs = new ArrayList<>();
        for (List<SearchResp.SearchResult> results : searchResp.getSearchResults()) {
            for (SearchResp.SearchResult result : results) {
                // COSINE 下 Milvus 的 distance 即余弦相似度（越大越相似）
                float score = result.getDistance() == null ? 0f : result.getDistance();
                // COSINE：分数越大越相似，低于阈值的视为不相关，不计入引用也不进 Prompt
                if (score < searchScoreThreshold) {
                    continue;
                }
                Object text = result.getEntity().get("text");
                if (text == null || text.toString().isBlank()) {
                    continue;
                }
                Object source = result.getEntity().get(SOURCE_FIELD);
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
