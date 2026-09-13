package cn.pottercoding.utils;

import com.alibaba.fastjson.JSONObject;
import io.milvus.v2.client.ConnectConfig;
import io.milvus.v2.client.MilvusClientV2;
import io.milvus.v2.common.DataType;
import io.milvus.v2.common.IndexParam;
import io.milvus.v2.service.collection.request.AddFieldReq;
import io.milvus.v2.service.collection.request.CreateCollectionReq;
import io.milvus.v2.service.collection.request.GetLoadStateReq;
import io.milvus.v2.service.collection.request.HasCollectionReq;
import io.milvus.v2.service.collection.request.LoadCollectionReq;
import io.milvus.v2.service.vector.request.InsertReq;
import io.milvus.v2.service.vector.request.SearchReq;
import io.milvus.v2.service.vector.response.InsertResp;
import io.milvus.v2.service.vector.response.SearchResp;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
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

        createCollectionIfAbsent();
    }

    /**
     * 集合不存在时才创建；已存在则确保其处于已加载状态。
     * 避免每次启动都重复触发创建/加载，导致加载超时。
     */
    private void createCollectionIfAbsent() {
        Boolean exists = milvusClient.hasCollection(HasCollectionReq.builder()
                .collectionName(collectionName)
                .build());

        if (Boolean.TRUE.equals(exists)) {
            System.out.println("[Milvus] collection already exists, ensure loaded: " + collectionName);
            milvusClient.loadCollection(LoadCollectionReq.builder()
                    .collectionName(collectionName)
                    .build());
            return;
        }

        System.out.println("[Milvus] creating collection: " + collectionName);
        createCollection();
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

        // 字段3：向量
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
     */
    public void insertData(String text, List<Float> vector) {
        List<JSONObject> data = new ArrayList<>();
        JSONObject jsonObject = new JSONObject();
        jsonObject.put("text", text);
        jsonObject.put("vector", vector);
        data.add(jsonObject);

        InsertReq insertReq = InsertReq.builder()
                .collectionName(collectionName)
                .data(data)
                .build();

        InsertResp insertResp = milvusClient.insert(insertReq);
        System.out.println(insertResp);
    }

    /**
     * 相似度检索（返回最相似的3条文本）
     */
    public List<String> searchSimilarText(List<Float> queryVector) {
        SearchReq searchReq = SearchReq.builder()
                .collectionName(collectionName)
                .data(Collections.singletonList(queryVector))
                .annsField("vector")
                .topK(3)
                .outputFields(Collections.singletonList("text")) // 使用输出字段
                .build();

        SearchResp searchResp = milvusClient.search(searchReq);

        List<List<SearchResp.SearchResult>> searchResults = searchResp.getSearchResults();
        List<String> resultTextList = new ArrayList<>();
        for (List<SearchResp.SearchResult> results : searchResults) {
            System.out.println("TopK results:");
            for (SearchResp.SearchResult result : results) {
                System.out.println(result);
                resultTextList.add(result.getEntity().get("text").toString());
            }
        }
        return resultTextList;
    }
}
