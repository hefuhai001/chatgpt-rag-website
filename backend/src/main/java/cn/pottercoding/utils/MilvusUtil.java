package cn.pottercoding.utils;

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
        // 1. Connect to Milvus server
        ConnectConfig connectConfig = ConnectConfig.builder()
                .uri(uri)
                .token(token)
                .build();

        milvusClient = new MilvusClientV2(connectConfig);

        ensureCollection();
    }

    /**
     * 确保集合存在、schema 正确且处于已加载状态：
     * 1. 不存在  -> 创建
     * 2. 存在但缺少 source 字段（旧版 schema）-> 删除后按新 schema 重建
     * 3. 存在且 schema 正确 -> 直接加载
     */
    private void ensureCollection() {
        Boolean exists = milvusClient.hasCollection(HasCollectionReq.builder()
                .collectionName(collectionName)
                .build());

        if (!Boolean.TRUE.equals(exists)) {
            System.out.println("[Milvus] creating collection: " + collectionName);
            createCollection();
            return;
        }

        DescribeCollectionResp desc = milvusClient.describeCollection(DescribeCollectionReq.builder()
                .collectionName(collectionName)
                .build());
        List<String> fieldNames = desc.getFieldNames();

        if (fieldNames == null || !fieldNames.contains(SOURCE_FIELD)) {
            System.out.println("[Milvus] schema outdated (missing '" + SOURCE_FIELD + "'), recreating: " + collectionName);
            milvusClient.dropCollection(DropCollectionReq.builder()
                    .collectionName(collectionName)
                    .build());
            createCollection();
            return;
        }

        System.out.println("[Milvus] collection already exists, ensure loaded: " + collectionName);
        milvusClient.loadCollection(LoadCollectionReq.builder()
                .collectionName(collectionName)
                .build());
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
        System.out.println(loaded);
    }

    /**
     * 插入文本+向量到Milvus
     *
     * @param source 来源文件名，用于后续按文档删除
     */
    public void insertData(String text, List<Float> vector, String source) {
        List<JSONObject> data = new ArrayList<>();
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("text", text);
        jsonObject.put("vector", vector);
        jsonObject.put(SOURCE_FIELD, source);
        data.add(jsonObject);

        InsertReq insertReq = InsertReq.builder()
                .collectionName(collectionName)
                .data(data)
                .build();

        milvusClient.insert(insertReq);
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
