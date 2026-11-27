# 企业智能知识库 · 后端（backend）

Spring Boot 服务，对外只提供 `/api/**` 接口：文档解析入库、RAG 问答（SSE 流式）、用户与对话记录管理。
前端工程在同级目录 `../frontend`，向量库部署在 `../milvus`。

## 技术栈

| 类别 | 技术 |
| ---- | ---- |
| 框架 | Spring Boot 3.4.13 / Java 17 |
| 持久层 | Spring Data JPA（Hibernate）+ MySQL 8 |
| 向量库 | Milvus 2.5.4（`milvus-sdk-java` 2.4.0） |
| 模型调用 | `com.openai:openai-java` 4.28.0，OpenAI 兼容协议（DeepSeek / DashScope） |
| 文档解析 | Apache PDFBox 2.0.30 |
| 密码加密 | `spring-security-crypto` 的 BCrypt（未引入完整 Spring Security） |
| API 文档 | Knife4j 4.5.0（Swagger / OpenAPI 3） |
| 构建 | Maven |

## 目录结构

```
backend/
├── pom.xml
└── src/
    ├── main/java/cn/pottercoding/
    │   ├── RagDemoApplication.java
    │   ├── client/          # ChatClient（对话）、EmbeddingClient（向量化）
    │   ├── config/          # WebConfig（CORS + SSE 线程池 sseExecutor）、KbInitializer（默认知识库兜底）
    │   ├── controller/      # RagController / UserController / ChatSessionController；admin/ 为管理端
    │   ├── entity/          # JPA 实体：KnowledgeBase / Document / User / ChatSession / ChatMessage
    │   ├── model/           # 对外出参 record
    │   ├── repository/      # Spring Data JPA 接口
    │   ├── service/         # RagService / KbService / UserService / ChatHistoryService / DocumentRegistry
    │   └── utils/           # MilvusUtil / PdfReaderUtil / TextSplitterUtil / TimeUtil
    ├── main/resources/
    │   ├── application.yml
    │   └── db/schema.sql    # 启动时自动执行的建表脚本
    └── test/java/           # 单元测试 + 集成测试
```

## 配置

配置集中在 **仓库根目录的 `.env`**（全项目唯一一份，模板 `.env.example`），`application.yml` 里不含任何密钥，可安全提交。
本地开发与 Docker 部署读的是同一个文件。

```dotenv
# 对话模型（DeepSeek）
DEEPSEEK_API_KEY=sk-xxx
DEEPSEEK_BASE_URL=https://api.deepseek.com/v1
DEEPSEEK_MODEL=deepseek-chat

# 向量化模型（阿里云百炼，DeepSeek 不提供 Embedding 接口）
EMBEDDING_API_KEY=sk-xxx
EMBEDDING_BASE_URL=https://dashscope.aliyuncs.com/compatible-mode/v1
EMBEDDING_MODEL=text-embedding-v4
EMBEDDING_DIMENSIONS=1024

# MySQL（主机名不用改：本地开发 localhost，容器内由 compose 覆盖）
MYSQL_HOST=localhost
MYSQL_PORT=3306
MYSQL_DATABASE=db_chatgpt_rag
MYSQL_USERNAME=root
MYSQL_PASSWORD=your-password
```

| 配置项 | `.env` 变量 | 默认值 |
| ------ | ----------- | ------ |
| `chat.api-key` | `DEEPSEEK_API_KEY` | 无（必填，缺失启动报错） |
| `chat.base-url` | `DEEPSEEK_BASE_URL` | `https://api.deepseek.com/v1` |
| `chat.model` | `DEEPSEEK_MODEL` | `deepseek-chat` |
| `embedding.api-key` | `EMBEDDING_API_KEY` / `DASHSCOPE_API_KEY` | 无（必填） |
| `embedding.base-url` | `EMBEDDING_BASE_URL` | `https://dashscope.aliyuncs.com/compatible-mode/v1` |
| `embedding.model` | `EMBEDDING_MODEL` | `text-embedding-v4` |
| `embedding.dimensions` | `EMBEDDING_DIMENSIONS` | 与 `milvus.vector-dim` 一致（1024） |
| `rag.chunk-size-tokens` | `RAG_CHUNK_SIZE_TOKENS` | `400`：每块 token 预算（中文约等于字数）；改后需重新上传文档 |
| `rag.chunk-overlap-ratio` | `RAG_CHUNK_OVERLAP_RATIO` | `0.12`：相邻块重叠比例，建议 0.10~0.15 |
| `milvus.search-top-k` | `MILVUS_SEARCH_TOP_K` | `5`：每次问答最多检索多少个片段 |
| `milvus.search-score-threshold` | `MILVUS_SEARCH_SCORE_THRESHOLD` | `0.5`：COSINE 相似度下限，低于该值不算引用、也不进 Prompt；设 `0` 关闭过滤 |
| `spring.datasource.*` | `MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_DATABASE` / `MYSQL_USERNAME` / `MYSQL_PASSWORD` | 本地 `db_chatgpt_rag` 库，自动创建；`MYSQL_URL` 可整串覆盖 |
| `spring.datasource.url` | `MYSQL_URL` | 可选，配置后优先于上面几个分项变量 |
| `server.port` | — | 固定 8080（容器对外端口由 `.env` 的 `BACKEND_PORT` 决定） |

> `.env` 通过 `spring.config.import: optional:file:../.env[.properties]` 导入，路径相对于**启动目录**，
> 所以在 `backend/` 下执行 Maven 命令即可自动读到仓库根目录的 `.env`。

## 启动

```bash
# 1. 准备配置（只需要一次，之后改配置也只改这个文件）
cp .env.example .env        # Windows: copy .env.example .env

# 2. 启动 Milvus 等依赖（在仓库根目录）
docker compose up -d

# 3. 启动后端
cd backend
mvn spring-boot:run
```

- 服务端口：`8080`
- 接口文档：<http://localhost:8080/doc.html>
- 启动时会自动：建库建表（`db/schema.sql`）、探测 Milvus 连通性、保证「默认知识库」登记存在；
  集合按需创建（新建知识库时建，或首次使用某库时懒加载），启动不会全量 ensure 所有集合
- 启动阶段就要连 Milvus：报 `无法连接 Milvus ... Connection refused` 说明 19530 没有服务，
  先起向量库；完整步骤与报错对照见 [../docs/RUNNING.md](../docs/RUNNING.md)

### 打包与容器运行

```bash
cd backend
mvn -DskipTests package      # 产物固定为 target/app.jar（finalName=app + spring-boot-maven-plugin）
java -jar target/app.jar     # 本地直接运行 fat jar
```

服务器上没有 Maven 时，用仓库根目录的 compose 在容器内打包（在根目录执行）：

```bash
docker compose --profile build run --rm backend-build   # → backend/target/app.jar
```

容器运行同样由根目录的 `docker-compose.yml` 负责（`--profile app`）：`eclipse-temurin:17-jre` 镜像以只读方式挂载
`backend/target/app.jar` 到 `/app/app.jar`，配置全部来自根目录 `.env`；容器内 `MYSQL_HOST` 被覆盖为
`host.docker.internal`（MySQL 在宿主机），`MILVUS_URI` 覆盖为 `http://milvus:19530`（同一 compose 网络的服务名）。

## API

接口按端分两层：

- **用户端** `/api/users`、`/api/sessions`、`/api/rag`：登录即可访问（登录、注册除外），缺失或过期令牌返回 401
- **管理端** `/api/admin/**`：在登录基础上还要求 `ADMIN` 角色，`AdminInterceptor` 校验失败返回 403

| 方法 | 路径 | 端 | 说明 |
| ---- | ---- | -- | ---- |
| `POST` | `/api/users/register` | 用户 | 注册：`{"username","password","nickname"}`，返回 `{"token","user"}`；系统首个用户为管理员 |
| `POST` | `/api/users/login` | 用户 | 登录：`{"username","password"}`，返回 `{"token","user"}`（`user.roles` 为角色编码） |
| `POST` | `/api/users/logout` | 用户 | 退出登录，当前令牌立即失效 |
| `GET` | `/api/users/me` | 用户 | 当前登录用户信息（身份取自令牌） |
| `POST` | `/api/sessions` | 用户 | 新建会话：`{"title"}`（归属取自令牌） |
| `GET` | `/api/sessions` | 用户 | 当前登录用户的会话列表（按最后活跃时间倒序） |
| `GET` | `/api/sessions/{id}/messages` | 用户 | 会话内消息（时间正序），仅限本人会话 |
| `DELETE` | `/api/sessions/{id}` | 用户 | 删除会话（消息级联删除），仅限本人会话 |
| `GET` | `/api/rag/kbs` | 用户 | 知识库列表（问答页的知识库选择器） |
| `GET` | `/api/rag/documents` | 用户 | 文档列表（只读）；`?kbId=` 只看某库，不传返回全部（侧边栏统计用） |
| `POST` | `/api/rag/chat/stream` | 用户 | **流式问答（SSE，前端在用）**：`{"question","sessionId?","kbIds?":["..."]}` |
| `POST` | `/api/rag/chat` | 用户 | 非流式问答（兼容旧调用方），支持 `kbIds`，返回**纯文本**答案 |
| `GET` | `/api/admin/kbs` | 管理 | 知识库列表（含 `docCount` / 模型 / 维度） |
| `POST` | `/api/admin/kbs` | 管理 | 新建知识库：`{"name","description"?}`，同步创建 Milvus 集合 |
| `PATCH` | `/api/admin/kbs/{kbId}` | 管理 | 改展示名 / 说明（集合名不可改） |
| `DELETE` | `/api/admin/kbs/{kbId}` | 管理 | 删除知识库：`dropCollection` + 删文档登记，**不可恢复** |
| `GET` | `/api/admin/kbs/{kbId}/documents` | 管理 | 该知识库的文档列表 |
| `POST` | `/api/admin/kbs/{kbId}/documents` | 管理 | 上传 PDF（`multipart/form-data`，字段名 `file`） |
| `DELETE` | `/api/admin/kbs/{kbId}/documents/{docId}` | 管理 | 删除文档及其全部分块 |
| `DELETE` | `/api/admin/kbs/{kbId}/documents` | 管理 | 清空该知识库（保留集合） |
| `GET` | `/api/admin/users` | 管理 | 用户列表（含角色编码） |
| `PUT` | `/api/admin/users/{id}/enabled` | 管理 | 启用/禁用：`{"enabled":true}` |
| `PUT` | `/api/admin/users/{id}/roles` | 管理 | 全量覆盖角色：`{"roles":["ADMIN"]}` |
| `GET` | `/api/admin/roles` | 管理 | 角色列表（含关联用户数） |
| `POST` | `/api/admin/roles` | 管理 | 新建角色：`{"code","name","description"}` |
| `PUT` | `/api/admin/roles/{id}` | 管理 | 修改名称与说明（编码不可改） |
| `DELETE` | `/api/admin/roles/{id}` | 管理 | 删除自定义角色（内置角色与有用户关联的角色不可删） |

> `kbIds` 为空时检索「默认知识库」（`kb-default`，沿用升级前的 `pdf_rag_collection`）；
> 不同 `embedding_model` 的知识库分数不可比，服务端按模型分组向量化后再合并排序。
>
> 旧的 `/api/admin/documents`（列表/上传/删除/清空）仍保留，等价于对默认知识库操作，方便老调用方平滑升级。
>
> 原 `GET /api/rag/import?path=` 已移除：它允许按服务器本地路径读文件，属于任意文件读取风险。

### 管理员从哪来

1. 全新部署时，**第一个注册的用户自动获得 `ADMIN`**，其余注册用户是 `USER`；
2. 从旧版本升级（已有用户但没有角色表数据）时，启动阶段 `AdminBootstrapRunner` 会把**最早注册的用户**提升为管理员，并打一条 WARN 日志；
3. 之后可在后台「用户管理」里给其他人分配 `ADMIN`。系统会阻止禁用或降级最后一个管理员，避免把自己锁在门外。

### 流式问答协议（`POST /api/rag/chat/stream`）

响应头 `Content-Type: text/event-stream`，事件按以下顺序推送：

| 事件 | data | 说明 |
| ---- | ---- | ---- |
| `start` | `{"sessionId":"..."}` | 连接已建立，开始检索 |
| `delta` | `{"content":"增量文本"}` | 反复出现，每次一段模型增量输出 |
| `done` | `{"refsCount":2,"refs":[{"source":"保修政策.pdf","score":0.87,"text":"..."}]}` | 回答结束，返回通过阈值过滤的引用片段 |
| `error` | `{"message":"..."}` | 生成失败（如向量化异常），之后连接关闭 |

`refs` 只包含 `score >= milvus.search-score-threshold` 的片段，数量是**真实命中数**（≤ `search-top-k`），
不是固定值；全部低于阈值时 `refsCount = 0`，Prompt 会明确告知模型「知识库中没有检索到相关内容」。

服务端流程：检索命中的片段先拼进 Prompt → `ChatClient.stream()` 调用模型 `stream=true` →
每个 chunk 通过 `SseEmitter` 立刻下发 → 全部结束后才把完整回答与 `refs` 写入 `chat_message`。
生成中途失败（含客户端断开）时，已生成的部分会以「回答中断」标记落库，避免历史里只剩提问。

示例（先登录拿令牌，后续请求都带上 `Authorization`）：

```bash
# 1. 登录（注册接口 /register 返回同样的结构），从响应里复制 token
curl -X POST http://localhost:8080/api/users/login \
  -H "Content-Type: application/json" \
  -d '{"username":"tester","password":"123456"}'
# => {"token":"<token>","user":{...}}

# 2. 新建会话（归属由令牌决定，请求体不再需要 userId）
curl -X POST http://localhost:8080/api/sessions \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <token>" \
  -d '{"title":"保修咨询"}'

# 3. 流式问答
curl -N -X POST http://localhost:8080/api/rag/chat/stream \
  -H "Content-Type: application/json" \
  -H "Accept: text/event-stream" \
  -H "Authorization: Bearer <token>" \
  -d '{"question":"保修期多久？","sessionId":"<sessionId>"}'

# 4. 非流式问答
curl -X POST http://localhost:8080/api/rag/chat \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer <token>" \
  -d '{"question":"保修期多久？","sessionId":"<sessionId>"}'
```

## 数据模型

### MySQL（`db/schema.sql`，启动时自动创建）

| 表 | 关键字段 | 说明 |
| -- | -------- | ---- |
| `rag_knowledge_base` | `id`、`name`（唯一）、`collection_name`（唯一）、`embedding_model`、`vector_dim`、`doc_count` | 知识库登记表，一个知识库对应一个 Milvus 集合 |
| `rag_document` | `id`、`kb_id`、`file_name`、`chunk_count`、`size_bytes`、`uploaded_at` | 文档登记表（Milvus 无法枚举文档），同名覆盖只在库内生效 |
| `sys_user` | `id`、`username`（唯一）、`password`（BCrypt）、`nickname`、`enabled` | 用户表 |
| `sys_role` | `id`、`code`（唯一，大写）、`name`、`description`、`built_in` | 角色表，内置 `ADMIN` / `USER`，由脚本幂等写入 |
| `sys_user_role` | `user_id` + `role_id`（联合主键，双 FK 级联） | 用户角色关联表（多对多） |
| `chat_session` | `id`、`user_id`（FK 级联）、`title`、`message_count`、`updated_at` | 会话表，标题取首个提问前 30 字 |
| `chat_message` | `id`、`session_id`（FK 级联）、`user_id`、`role`、`content`、`refs` | 对话记录，`refs` 存检索片段 JSON |

建表由 SQL 脚本统一管理，因此 `spring.jpa.hibernate.ddl-auto=none`；实体在 `entity/` 包，出参为 `model/` 下的 record。

### Milvus 集合（一个知识库一个集合）

命名：`kb_<知识库 ID 去横线转小写>`；升级前的默认知识库沿用 `pdf_rag_collection`，存量数据零迁移。

| 字段 | 类型 | 说明 |
| ---- | ---- | ---- |
| `id` | Int64 | 主键，autoID |
| `text` | VarChar(2000) | 文本分块 |
| `doc_id` | VarChar(64) | = `rag_document.id`，删除与溯源的主键 |
| `chunk_index` | Int32 | 分块序号 |
| `source` | VarChar(512) | 来源文件名（仅展示；旧集合无 `doc_id` 时退化为按它删除） |
| `vector` | FloatVector(dim) | 文本向量，`AUTOINDEX` + `COSINE`，维度取自知识库登记 |

> 集合按需创建/加载：`KbService` 新建知识库时建集合，检索时 `MilvusUtil.ensureCollection` 懒加载并缓存结果。
> 已有集合 schema 缺少必要字段时抛异常提示人工处理，**不会自动删表**（删表会清空整个知识库）。

## 测试

```bash
cd backend
mvn test       # 105 个用例，不依赖 Milvus / MySQL / API Key
```

| 测试类 | 类型 | 覆盖内容 |
| ------ | ---- | -------- |
| `UserServiceTest` | Mockito | 注册校验、重复用户名、BCrypt 入库、登录成功/失败/禁用 |
| `ChatHistoryServiceTest` | Mockito | 默认标题、长标题截断、首问生成标题、消息计数、异常分支 |
| `RagServiceTest` | Mockito | Prompt 拼接、流式增量透传、refs（来源/相似度）、无命中时的提示、带会话落库顺序、中断保留部分回答、越权拦截、多知识库按模型分组检索与合并排序、空库跳过 |
| `RagControllerTest` | MockMvc | SSE 事件序列（start/delta/done）、error 事件、空 question 400、`kbIds` 透传 |
| `DocumentRegistryTest` | Mockito | 实体↔record 映射、库内按文件名查最新、按库清空、计数 |
| `KbServiceTest` | Mockito | 建库时生成集合名、重名/空名校验、落库失败回滚集合、删除保护（至少保留一个库）、默认库回退、文档数实算 |
| `UserControllerTest` / `ChatSessionControllerTest` | MockMvc | 出入参与 200/400、错误信息透传、响应不含密码 |
| `RepositoryIntegrationTest` | `@DataJpaTest` + H2 | 唯一约束、会话消息读写、知识库读写、文档按库排序/删除 |
| `TimeUtilTest` / `TextSplitterUtilTest` | 单测 | 时间转换、文本分块边界 |

集成测试使用 H2 内存库并由 Hibernate `create-drop` 建表，不会影响本地 MySQL。

## 常见问题

### 启动直接失败：`无法连接 Milvus ... Connection refused ... :19530`

后端在 `MilvusUtil.init()` 里做启动连通性探测，Milvus 没起就拒绝启动。先在仓库根目录执行
`docker compose up -d`，等 `docker compose ps` 中 milvus 变为 `healthy` 再启动后端；不用 Docker 时可改
`.env` 的 `MILVUS_URI` / `MILVUS_TOKEN` 指向云上实例。完整排查见 `../docs/RUNNING.md`。

### 上传/问答返回 500，日志里有 `Invocation of init method failed`（milvusUtil）

Milvus 挂了或 MinIO 的桶被删除，见 `../docs/MILVUS.md` 的「不要删除 a-bucket」。

### 向量化 400：`Access denied ... account is in good standing`

阿里云百炼账号欠费或未结清账单（响应 `code: Arrearage`），与模型名无关。
到 [百炼控制台](https://bailian.console.aliyun.com) 充值/结清后重试，或换用其他 OpenAI 兼容的 Embedding 服务。

### 上传成功但接口返回 500（Jackson 版本冲突）

Spring Boot 3.4 / Spring Framework 6.2 需要 Jackson 2.18+。不要在 `pom.xml` 中显式锁定旧的 Jackson 版本，
否则会抛 `NoSuchMethodError: 'PropertyName PropertyName.merge(...)'`。

### 接口返回 XML 而不是 JSON

类路径上有 `jackson-dataformat-xml`（Knife4j 带入），请求不带 `Accept` 头时可能被协商成 XML。
调用方带上 `Accept: application/json` 即可。

## 相关文档

- [../docs/RUNNING.md](../docs/RUNNING.md)：本地运行步骤与启动报错对照
- [../docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md)：分层、时序、SSE 协议与设计取舍
- [../docs/RAG-TUNING.md](../docs/RAG-TUNING.md)：分块、topK、相似度阈值调优
- [../docs/DEPLOYMENT.md](../docs/DEPLOYMENT.md)：部署与环境变量
- [../CONTRIBUTING.md](../CONTRIBUTING.md)：测试与提交规范
