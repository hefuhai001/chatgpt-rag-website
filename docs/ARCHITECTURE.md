# 架构说明（ARCHITECTURE）

本文描述系统的模块划分、数据流与关键设计取舍。运行方式见 [README](../README.md)，
检索参数调优见 [RAG-TUNING](RAG-TUNING.md)，部署见 [DEPLOYMENT](DEPLOYMENT.md)，
多知识库演进方案见 [MULTI-KB](MULTI-KB.md)。

## 1. 系统边界

前后端分离的 RAG 知识库问答系统，三个可独立部署的部分：

```
浏览器
  │  HTTP（/api）
  ▼
frontend ── 开发：Vite dev server :5173（/api 代理）
            生产：Nginx :8081（静态资源 + /api 反代，SSE 不缓冲）
  │
  ▼
backend（Spring Boot :8080）
  ├─▶ Milvus :19530       向量 + 文本分块（一个知识库一个集合）
  ├─▶ MySQL :3306         用户 / 会话 / 消息 / 文档登记（db_chatgpt_rag 库）
  ├─▶ 对话模型             DeepSeek deepseek-chat（OpenAI 兼容，stream=true）
  └─▶ 向量化模型           阿里云百炼 text-embedding-v4（OpenAI 兼容）
```

后端不保存 PDF 原文件，只把解析出的文本分块与向量写入 Milvus。

## 2. 代码分层

### 后端 `backend/src/main/java/cn/pottercoding/`

| 包 | 职责 | 关键类 |
| -- | ---- | ------ |
| `controller` | 用户端接口：参数校验与协议转换，不含业务逻辑；错误统一由 `GlobalExceptionHandler` 转成 `{"message"}` | `RagController`（只读文档 + SSE 问答）、`UserController`、`ChatSessionController` |
| `controller/admin` | 管理端接口（`/api/admin/**`），由 `AdminInterceptor` 前置校验 ADMIN 角色 | `AdminKbController`、`AdminDocumentController`、`AdminUserController`、`AdminRoleController` |
| `service` | 业务编排与事务边界 | `RagService`（RAG 主流程）、`KbService`（知识库与集合生命周期）、`ChatHistoryService`、`UserService`、`RoleService`、`AdminUserService`、`DocumentRegistry` |
| `client` | 外部模型调用，屏蔽供应商差异 | `ChatClient`（流式对话）、`EmbeddingClient`（向量化 + 错误翻译，支持按知识库指定模型与维度） |
| `utils` | 工具与资源管理 | `MilvusUtil`（多集合管理 + 检索，无单例集合名）、`PdfReaderUtil`、`TextSplitterUtil`、`TimeUtil` |
| `entity` / `repository` | JPA 实体与仓储 | `KnowledgeBaseEntity`、`DocumentEntity`、`UserEntity`、`RoleEntity`、`UserRoleEntity`、`ChatSessionEntity`、`ChatMessageEntity` |
| `model` | 对外出参 record | `KnowledgeBase`、`RagAnswer`、`RagRef`、`ChatMessage`、`ChatSession`、`DocumentMeta`、`UserProfile`、`RoleInfo`、`AdminUserView` |
| `auth` | 令牌存储与请求级身份注入 | `TokenStore`、`AuthInterceptor`、`AdminInterceptor`、`@CurrentUserId` |
| `config` | 基础设施配置 | `WebConfig`（CORS + 拦截器注册 + `sseExecutor` 线程池）、`KbInitializer`（启动时补齐默认知识库） |

约定：`utils` 里的纯函数不注入 Spring（`MilvusUtil` 因管理集合生命周期而例外），
`client` 不做业务判断，事务只出现在 `service` 的 `@Transactional` 方法上。

### 前端 `frontend/src/`

| 目录 | 职责 |
| ---- | ---- |
| `api/` | 唯一出网层：`http.ts` 封装 fetch 与 SSE 解析；`rag.ts`、`sessions.ts`、`users.ts`（用户端）、`admin.ts`（管理端）描述接口 |
| `stores/` | Pinia：`auth`（登录态 + localStorage + `isAdmin`）、`chat`（消息/会话/流式追加）、`documents`（只读列表）、`ui`（移动端抽屉） |
| `views/` | 页面：`LoginView`、`ChatView`（用户端）、`AdminView`（后台，三个面板切换） |
| `components/` | `AppSidebar`、`AppHeader`、`MarkdownMessage`（Markdown 渲染 + 流式光标）；`admin/` 下为文档、用户、角色三个面板 |
| `utils/` | `markdown.ts`：markdown-it 配置 + DOMPurify 净化 |
| `router/` | `/login` 公开；`/chat` 需登录；`/admin` 需 `meta.requiresAdmin`（非管理员回落到 `/chat`） |

三条硬约定：组件不发请求、store 不碰 DOM、`api` 层不碰状态。

## 3. 存储职责

### MySQL（`backend/src/main/resources/db/schema.sql`，启动时自动执行）

| 表 | 用途 | 关键约束 |
| -- | ---- | -------- |
| `rag_knowledge_base` | 知识库登记（Milvus 无法枚举知识库） | `name` / `collection_name` 唯一；`embedding_model` + `vector_dim` 建库后不可变 |
| `rag_document` | 已入库文档登记（Milvus 无法枚举文档） | `kb_id` + `uploaded_at` 索引；同名上传只在同一知识库内覆盖 |
| `sys_user` | 用户 | `username` 唯一；密码为 BCrypt 哈希 |
| `sys_role` | 角色 | `code` 唯一；内置 `ADMIN` / `USER` 由脚本幂等写入，`built_in=1` 不可删 |
| `sys_user_role` | 用户-角色关联 | 联合主键 `(user_id, role_id)`，双外键级联删除 |
| `chat_session` | 会话 | 外键 `user_id → sys_user` 级联删除；标题取首问前 30 字 |
| `chat_message` | 对话记录 | 外键 `session_id → chat_session` 级联删除；`refs` 存片段 JSON |

建表交给 `schema.sql`（`CREATE TABLE IF NOT EXISTS`），因此 `spring.jpa.hibernate.ddl-auto=none`。

### Milvus 集合（一个知识库一个集合）

集合名为 `kb_<知识库 ID 去横线转小写>`；升级前的默认知识库沿用 `pdf_rag_collection`，存量数据无需迁移。
详细设计与选型见 [MULTI-KB](MULTI-KB.md)。

| 字段 | 类型 | 说明 |
| -- | ---- | ---- |
| `id` | Int64（autoID） | 主键 |
| `text` | VarChar(2000) | 分块文本 |
| `doc_id` | VarChar(64) | = `rag_document.id`，按文档删除的主键 |
| `chunk_index` | Int32 | 分块序号 |
| `source` | VarChar(512) | 来源文件名，仅展示用 |
| `vector` | FloatVector(dim) | `AUTOINDEX` + `COSINE`，维度取自 `rag_knowledge_base.vector_dim` |

集合按需创建：新建知识库时 `KbService` 建集合，检索时 `MilvusUtil.ensureCollection` 懒加载并缓存就绪状态
（不再在启动时全量 ensure）。已存在集合缺少必要字段时抛异常提示人工处理，**不会自动删表**
（删表会清空整个知识库，属于不可恢复操作）。旧版集合没有 `doc_id` 时，删除退化为按 `source` 匹配。

### 浏览器

`localStorage.rag.token` 存登录令牌、`localStorage.rag.user` 存 `UserProfile`，
`api/http.ts` 统一注入 `Authorization: Bearer <token>`；后端令牌存内存（`auth.token-ttl-minutes`，默认 12 小时），
服务重启后失效，此时 `/users/me` 返回 401，`App.vue` 会跳回登录页。

## 4. 关键流程

### 4.1 文档上传

```
POST /api/admin/kbs/{kbId}/documents (multipart, 字段名 file)
  └─ AdminDocumentController.upload
       ├─ 校验非空 + .pdf 后缀
       └─ RagService.importPdf
            ├─ KbService.require                  取知识库（模型 / 维度 / 集合名）
            ├─ PdfReaderUtil.readPdfToString      PDFBox 抽取文本层（无 OCR）
            ├─ TextSplitterUtil.splitText         token 预算 400、句子级重叠 12%、段落/标题优先
            ├─ embeddingClient.embedAll            按知识库的模型与维度、batch-size（默认 10）分批请求
            ├─ 同名文件：milvusUtil.deleteDocument + documentRegistry.remove（仅限本库）
            ├─ milvusUtil.insertBatch              一次请求写入全部分块（带 doc_id / chunk_index）
            └─ documentRegistry.add(meta)         写 rag_document
```

上传是同步阻塞的：文件越大、分块越多，接口耗时越长，没有后台任务队列。
向量化在删除旧数据之前完成，失败时旧版本仍然可用。

### 4.2 流式问答（SSE）

```
前端 chat.send()
  ├─ 无 sessionId → POST /api/sessions 建会话（标题=问题前 30 字）
  └─ POST /api/rag/chat/stream
       └─ RagController.chatStream
            ├─ question 为空 → 400（不创建 emitter）
            ├─ SseEmitter(5min) + sseExecutor 异步执行
            └─ RagService.chatStream
                 ├─ requireSession + 校验会话归属（越权 → IllegalArgumentException）
                 ├─ appendMessage(user)             先落提问
                 ├─ askStream
                 │    ├─ searchAcross(kbIds)           按 embedding_model 分组向量化（同模型只 embed 一次）
                 │    │    └─ 每个库 milvusUtil.search  topK=5、阈值过滤、按分数降序
                 │    ├─ 各库结果合并后全局降序取 topK
                 │    ├─ 拼接 Prompt（无命中时写入“没有检索到相关内容”）
                 │    └─ ChatClient.stream → 每个 chunk 回调 onDelta
                 ├─ 每个 delta →  emitter.send(event=delta)
                 └─ 结束后 appendMessage(assistant, 全文, refs JSON)
```

事件协议：

| 事件 | data | 时机 |
| ---- | ---- | ---- |
| `start` | `{"sessionId":"..."}` | 连接建立、开始检索 |
| `delta` | `{"content":"增量文本"}` | 每个模型 chunk |
| `done` | `{"refsCount":n,"refs":[{"source","score","text"}]}` | 生成结束且已落库 |
| `error` | `{"message":"..."}` | 检索/生成失败；连接随后关闭 |

失败与断开：

- 生成中途异常（含客户端断开）→ 已生成内容以「（回答中断）」落库，避免历史只剩提问
- 客户端断开时 `SseEmitter.send` 抛 `ClientGoneException`，直接 `complete()`，不再写错误事件
- 前端收到 `error` 事件即抛错，由 store 决定展示错误还是保留已输出内容

### 4.3 历史回放

```
侧边栏点击会话 → GET /api/sessions/{id}/messages
  └─ store.openSession：按 role 映射 user / bot，解析 refs
       ├─ 新格式 [{"source","score","text"}]
       └─ 旧格式 ["片段A"]（兼容：来源为空、分数 0）
```

前端 `refs` 只用于展示（展开查看来源/相似度/原文），不参与重新生成。

## 5. 关键设计取舍

| 决策 | 原因 | 代价 |
| ---- | ---- | ---- |
| 文档元数据放 MySQL，不只用 Milvus | Milvus 只能检索，无法枚举“有哪些文档” | 两处数据需保持一致（删除时两边都动） |
| 提问先落库、回答最后落库 | 生成失败也有提问记录；回答能拿到完整文本与 refs | 生成期间历史里只有提问 |
| SSE 而非 WebSocket | 单向推送、可复用 POST 与现有鉴权/错误码 | 无内置重连，需前端自行处理中断 |
| 独立 `sseExecutor` 线程池 | 不占用 Tomcat 请求线程，慢客户端不影响他人 | 线程池耗尽时排队（队列 64） |
| `refs` 存 JSON 字段，不建关联表 | 只整体读写、没有按片段查询需求 | 无法按片段做统计/索引 |
| 前端用 fetch 解析 SSE | `EventSource` 不支持 POST 与自定义请求体 | 需要手写分帧逻辑（已兼容 `\r\n` 与粘包） |

## 6. 已知边界

- **令牌鉴权是单机内存实现**：登录/注册签发随机令牌（`TokenStore`），`AuthInterceptor` 校验
  `Authorization: Bearer` 并把用户 ID 注入业务接口，会话读写都按归属校验；令牌存内存、不支持多实例共享，
  生产应换成 JWT 或 Redis。CORS 已改为配置化白名单（`app.cors.allowed-origins`），不再使用 `*`
- **知识库全局共享**：知识库与文档对所有登录用户可见，没有按用户/角色划分知识库的权限模型；
  问答页选择「检索范围」只影响本次召回，不做访问控制
- **知识库数量与内存**：每个被检索的集合都要 load 进 query node，集合过多会占内存，适合知识库数量 ≲ 200；
  超出时应改用「单集合 + `kb_id` 标量过滤 / Partition Key」，见 [MULTI-KB](MULTI-KB.md) 第 2 节
- **角色只用于后台准入**：目前仅 `ADMIN` 影响权限（`/api/admin/**` 放行），自定义角色只是标签，
  没有细粒度权限（如「只读管理员」），也还没有按角色区分的接口；角色变更即时生效（后台每个请求查一次库）
- **无 OCR**：扫描版 PDF 解析不出文本，上传会因“未解析出文本”失败
- **无重排与混合检索**：纯向量召回，无 BM25 / rerank
- **分块重叠有限**：相邻块只有 10%~15% 的句子级重叠，跨块的指代仍需结合原始文档核对
- **无分页**：文档列表与会话列表一次性返回
- **SSE 无续传**：断线后本次回答不重试，已生成部分保留在页面与历史中；
  前端提供「停止」按钮，通过 `AbortController` 主动中断本次生成
