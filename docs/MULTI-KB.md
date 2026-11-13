# 多知识库设计（MULTI-KB）

本文说明「单集合 `pdf_rag_collection`」到「多知识库」的设计与落地方式：Milvus 侧的数据模型、
MySQL 侧的元数据、后端代码改造、接口约定与坑位清单。**当前代码已按第 7 节的顺序实现完毕。**

核心约定：Milvus 的 Database 固定为 `default`，**一个知识库 = 一个 Collection**；
升级前的默认知识库 `kb-default` 继续沿用集合 `pdf_rag_collection`，存量数据无需迁移。

相关文档：[ARCHITECTURE](ARCHITECTURE.md)（模块划分）、[MILVUS](MILVUS.md)（服务编排与运维）、
[RAG-TUNING](RAG-TUNING.md)（检索参数）。

## 1. 概念对照（先看这一节）

Milvus 的层级是 4 层，本方案只用到前 3 层：

```
Milvus 实例（milvus-standalone:19530）
└── Database「default」                     ← 库，类比 MySQL 的 database
    └── Collection「pdf_rag_collection」     ← 集合，类比 MySQL 的表
        ├── Schema：id / text / source / vector
        ├── Index：vector 字段的 AUTOINDEX(COSINE)
        └── Partition「_default」             ← 分区（Attu 显示为 Default partition）
            └── Segment（内部自动切分，无需关心）
```

| 概念 | 是什么 | 在本项目中的作用 |
| ---- | ------ | ---------------- |
| **Database（库）** | 最上层逻辑隔离容器，客户端不指定就是 `default` | 单实例单业务，固定用 `default`，不参与多知识库设计 |
| **Collection（集合）** | 有固定 schema 的向量表，**检索的基本单位** | 一个知识库 = 一个集合 |
| **Partition（分区）** | 集合内部的数据分组，可用于缩小检索范围 | 只用内置 `_default`，不做业务用途 |

三个必须知道的硬约束：

- **向量维度建表后不可改**：`milvus.vector-dim=1024` 一旦建表就固定，换 embedding 模型必须新建集合。
- **索引与度量方式不可改**：当前为 `AUTOINDEX` + `COSINE`。
- **schema 不可增量改列**：所以 `MilvusUtil.ensureCollection()` 发现旧表缺 `source` 字段时选择抛异常，而不是自动重建。

## 2. 隔离方案选型：放在 Collection 层，不是 Database 层

「每个知识库一个 Milvus database」技术上可行，但对该项目属于过度设计：

- Milvus 的 **database 是权限/实例级隔离**，一次 `search` 只能在同一个 database 内，**跨库检索办不到**，
  而 RAG 常见需求是「在 2~3 个知识库里一起找」。
- `databaseName` 是 `ConnectConfig` 的连接级参数，动态切库要维护多个 client 或反复重连。
- Attu / 备份 / 监控都按 database 分组，库一多管理成本陡增。

**结论：Database 固定 `default`，把「知识库」映射到 Collection。**
只有当未来出现「不同租户数据必须完全不可见 + 独立备份恢复 + 独立配额」时，才升级为
`tenant_{tenantId}` database，其内部仍是 KB → collection。

| 方案 | 隔离强度 | 联合检索 | 删除粒度 | 适用场景 |
| ---- | -------- | -------- | -------- | -------- |
| **A. KB = Collection（推荐）** | 强（物理分表） | 应用层并行 + 合并 | `dropCollection` 最干净 | 知识库数量 ≲ 200 |
| B. 单 Collection + `kb_id` 标量过滤 | 逻辑 | 天然支持 | 按 filter 删 | 库多但数据量小 |
| C. 单 Collection + Partition Key=`kb_id` | 逻辑 | 天然支持 | 按分区删 | 多租户（> 100 个库） |
| D. KB = Database | 最强 | **不支持** | drop database | 需要硬隔离 / 独立权限 |

下文只展开方案 A，B/C 仅在第 6 节给出升级路径。

## 3. Milvus 侧设计

### 3.1 命名规范

```text
database   : default                              （固定，不随知识库变化）
collection : kb_<kbId 去横线转小写>                例：kb_9f3a2c11e0b44d7a
partition  : 只用 _default，不做业务用途
```

**集合名绝不能包含知识库展示名**：Milvus 集合名只允许字母/数字/下划线、不能以数字开头，
中文名、改名、重名都会逼着重建集合。用户名与展示名一律存 MySQL，集合名用 ID 派生、创建后不可变。

### 3.2 Schema（比现在多两个字段）

现状字段为 `id / text / source / vector`，其中 `source` 用文件名当删除键，
同名文件、文件改名、跨库重名都会出错。建议改为：

| 字段 | 类型 | 说明 |
| ---- | ---- | ---- |
| `id` | Int64, autoID | 主键，Milvus 自动生成 |
| `text` | VarChar(2000) | 分块正文 |
| `doc_id` | VarChar(64) | = `rag_document.id`（UUID），删除与溯源都靠它 |
| `chunk_index` | Int32 | 第几块，便于调试召回顺序 |
| `source` | VarChar(512) | 文件名，仅展示用 |
| `vector` | FloatVector(dim) | 维度取自 `rag_knowledge_base.vector_dim` |

索引：`fieldName=vector`，`IndexType.AUTOINDEX`，`MetricType.COSINE`（与现状一致）。

方案 A 下**不需要** `kb_id` 字段——集合本身就是隔离边界，加了只浪费空间；
将来若合并到方案 B/C 再加。

**旧集合兼容**：升级前的 `pdf_rag_collection` 没有 `doc_id` / `chunk_index`。`MilvusUtil` 会缓存每个集合的
字段列表：插入时按实际字段裁剪，删除时优先按 `doc_id`、缺失则退化为按 `source`（文件名）；
检索的 `outputFields` 也不再包含不存在的字段。因此**不需要重建旧集合**。

### 3.3 集合生命周期

| 操作 | 动作 |
| ---- | ---- |
| 新建知识库 | 写 `rag_knowledge_base` → `createCollection` + `loadCollection` |
| 上传文档 | 先 `embed` 全部分块（最易失败的一步）→ 按 `doc_id` 删旧 → `insertBatch` → 写 `rag_document` |
| 删除文档 | `delete(filter: doc_id == "xxx")` + 删 MySQL 行 |
| 清空知识库 | `delete(filter: id >= 0)`，保留集合 |
| 删除知识库 | `dropCollection` + 删 MySQL 记录 |
| 应用启动 | **不再全量 ensure**（库多会拖慢启动），改为按需懒加载 + 可选后台预热 |

## 4. MySQL 元数据设计

Milvus 只存向量和文本，无法枚举「有哪些知识库」，必须由 MySQL 做权威目录。

新增表：

```sql
CREATE TABLE IF NOT EXISTS rag_knowledge_base
(
    id              VARCHAR(64)  NOT NULL COMMENT '知识库 ID（UUID）',
    name            VARCHAR(128) NOT NULL COMMENT '展示名称（可改）',
    collection_name VARCHAR(128) NOT NULL COMMENT 'Milvus 集合名（创建后不可变）',
    embedding_model VARCHAR(64)  NOT NULL COMMENT '向量模型，决定维度与分数可比性',
    vector_dim      INT          NOT NULL COMMENT '向量维度',
    description     VARCHAR(255) NOT NULL DEFAULT '' COMMENT '说明',
    doc_count       INT          NOT NULL DEFAULT 0 COMMENT '文档数（展示用）',
    created_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) COMMENT '创建时间',
    updated_at      DATETIME(3)  NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3) COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_rag_kb_name (name),
    UNIQUE KEY uk_rag_kb_collection (collection_name)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COLLATE = utf8mb4_general_ci COMMENT ='知识库登记表';

-- 默认库记录不写死在这里：由 KbInitializer 启动时按配置的模型/维度补齐
-- （id=kb-default、collection_name=pdf_rag_collection），避免 SQL 与 .env 不一致
```

`rag_document` 新增的列：

```sql
kb_id      VARCHAR(64)  NOT NULL DEFAULT 'kb-default' COMMENT '所属知识库',
-- 唯一性从「全局文件名唯一」收敛为「库内文件名唯一」
KEY idx_rag_document_kb (kb_id, uploaded_at)
```

`CREATE TABLE IF NOT EXISTS` 对已存在的表不生效，因此 `schema.sql` 里还带了一段
基于 `information_schema` 判断的幂等 `ALTER`（先 `PREPARE` 再 `EXECUTE`），旧库启动时自动补列与索引，
不需要手工迁移。

对应改造 `DocumentRegistry.findByFileName(fileName)` → `DocumentRegistry.findByFileName(kbId, fileName)`。
这是多知识库**必须**改的一点：同名文件覆盖的语义要从全局收敛到库内。

## 5. 后端改造

### 5.1 `MilvusUtil` 去单例状态（核心）

改造前 `collectionName` 是 `@Value` 注入的实例字段，这是多知识库最大的障碍。现在所有方法都带集合名：

```java
public void ensureCollection(String collectionName, int vectorDim);
public void insertBatch(String collectionName, List<String> texts,
                        List<List<Float>> vectors, String docId, String source);
public long deleteDocument(String collectionName, String docId, String source);
public long deleteAll(String collectionName);
public List<RagRef> search(String collectionName, List<Float> queryVector);
public void dropCollection(String collectionName);
```

配套实现：

- `init()` 只建 client + 一次 `hasCollection` 探活，不再 ensure 任何集合。
- 就绪缓存用 `ConcurrentHashMap<String, Boolean> + computeIfAbsent`，同一集合只 prepare 一次；
  prepare 内部完成「不存在就创建、存在就校验字段并 load」。
- 字段缓存 `Map<String, Set<String>>`，用于兼容旧 schema（没有 `doc_id` / `chunk_index`）。
- `vector-dim` 从全局配置改为**按知识库取**（`rag_knowledge_base.vector_dim`），
  `EmbeddingClient` 提供 `embed(text, model, dimensions)` 重载。
- 保留安全策略：已存在集合缺少 `id`/`text`/`vector` 时抛异常而不是自动 `dropCollection`。
- 删除知识库时 `dropCollection` 并清理就绪/字段缓存。

### 5.2 多知识库联合检索

应用层合并，比 Milvus 多集合搜索更可控、版本兼容性更好：

```java
// RagService#searchAcross
List<KnowledgeBase> candidates = resolveKnowledgeBases(kbIds).stream()
        .filter(kb -> kb.docCount() > 0)      // 空库直接跳过，省一次 load 与检索
        .toList();

// 不同模型的向量空间不同，按 "模型#维度" 分组分别向量化
Map<String, List<KnowledgeBase>> byModel = candidates.stream()
        .collect(Collectors.groupingBy(
                kb -> kb.embeddingModel() + "#" + kb.vectorDim(),
                LinkedHashMap::new, Collectors.toList()));

List<RagRef> merged = new ArrayList<>();
for (List<KnowledgeBase> group : byModel.values()) {
    KnowledgeBase head = group.get(0);
    List<Float> qv = embeddingClient.embed(question, head.embeddingModel(), head.vectorDim());
    for (KnowledgeBase kb : group) {
        kbService.ensureReady(kb);
        merged.addAll(milvusUtil.search(kb.collectionName(), qv));
    }
}
merged.sort(Comparator.comparingDouble(RagRef::score).reversed());
return searchTopK > 0 && merged.size() > searchTopK
        ? new ArrayList<>(merged.subList(0, searchTopK))
        : merged;
```

**必须写进设计约束的一条**：不同 embedding 模型产生的相似度分数**不可比**。
要么限制「一次问答只能选同一模型的库」，要么改用 RRF（按名次融合）而不是按分数排序。
个人项目建议前者，简单可靠。

### 5.3 服务层职责

| 类 | 职责 |
| -- | ---- |
| `KbService`（新增） | 知识库 CRUD、建/删集合、懒加载就绪缓存、docCount 维护 |
| `RagService` | 方法签名增加 `kbIds`，走 `searchAcross`；上传/删除/清空按 `kbId` 路由 |
| `DocumentRegistry` | 查询与去重全部带 `kbId` |

## 6. 接口约定

```text
GET    /api/admin/kbs                       知识库列表（含 docCount / 模型 / 维度）
POST   /api/admin/kbs                       {name, description} → 生成 id 并建集合
PATCH  /api/admin/kbs/{kbId}                改展示名 / 描述（collectionName 不可改）
DELETE /api/admin/kbs/{kbId}                dropCollection + 删文档登记（至少保留一个库）

POST   /api/admin/kbs/{kbId}/documents      上传（multipart，仅 PDF）
GET    /api/admin/kbs/{kbId}/documents      文档列表
DELETE /api/admin/kbs/{kbId}/documents/{docId}
DELETE /api/admin/kbs/{kbId}/documents      清空本库

GET    /api/rag/kbs                         用户端可选知识库（只读）
GET    /api/rag/documents[?kbId=]           不传返回全部（侧边栏统计）
POST   /api/rag/chat/stream                 body 增加 "kbIds": ["kb-default"]
```

兼容策略：

- `kbIds` 缺省或为空 → 回落到 `kb-default`；该库被删时退回第一个知识库（`KbService#defaultKbId`）。
- 单数字段 `kbId` 也接受（等价于 `kbIds: ["..."]`）。
- 旧的 `/api/admin/documents` 四个接口保留，等价于对默认知识库操作，老前端不改也能跑。
- `chat_message.refs` 只存引用片段，未额外记录检索范围（需要时再加列）。

## 7. 实施状态

按此顺序落地，当前代码已完成 1~5：

1. ✅ **建表 + 默认库记录**：`rag_knowledge_base` 新增；`rag_document` 加 `kb_id` 与索引
   （旧库通过 `schema.sql` 里的幂等 `ALTER` 自动补列）；默认库由 `KbInitializer` 启动时补齐。
2. ✅ **`MilvusUtil` 去状态化**：所有方法带 `collectionName`，就绪状态与字段列表进程内缓存。
3. ✅ **`KbService`**：知识库 CRUD、建/删集合、懒加载就绪、文档数实算。
4. ✅ **文档接口带 `kbId`**：`DocumentRegistry` 全部查询按库隔离，后台面板支持知识库切换/新建/改名/删除。
5. ✅ **问答带 `kbIds`**：`searchAcross` 按模型分组检索后合并；问答页增加「检索范围」选择。
6. ⛔ **存量数据重命名**（`pdf_rag_collection` → `kb_{id}`）：**不做**——Milvus 没有 rename，
   只能重导；让默认库继续沿用现有集合更省事。

## 8. 坑位清单

- **集合名不可变**：名字里别带业务信息，改名只改 MySQL 的 `name`。
- **`load` 占内存**：每个被检索的集合都要 load 进 query node。100 个库全 load 会吃内存，
  因此懒加载；但不建议主动 `release`（下次检索要重新 load，有延迟）。
- **维度绑定模型**：`vector_dim` 存在库上，换 embedding 模型必须新建知识库并重新导入。
- **删库不可恢复**：`dropCollection` 前必须二次确认。
- **一致性**：默认 Bounded，插入后立刻检索可能查不到（秒级）。上传后立即提问的自动化测试要留缓冲，
  或临时使用 Strong 一致性。
- **`deleteAll` 只是标记删除**：物理清理由 compaction 完成，磁盘不会马上下降；
  要真正回收就 `dropCollection` 后重建。
- **Attu 里会看到多个集合**（<http://localhost:8000>）：按 `kb_` 前缀识别；
  MinIO 的 `a-bucket` 仍然**不要手动动**（见 [MILVUS](MILVUS.md)）。
- **方案 B/C 的升级路径**（库数量超过几百时）：保持单集合，schema 增加 `kb_id`，
  检索时 `filter="kb_id in [...]"`；库数上千则把 `kb_id` 设为 `isPartitionKey(true)`，
  此时 Milvus 自动哈希分区（上限 1024），检索必须带 `kb_id` 过滤才能命中分区裁剪。
