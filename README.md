# 企业智能知识库 · RAG 问答系统

基于 **Spring Boot 3 + DeepSeek + Milvus** 构建的 RAG（检索增强生成）知识库问答系统。
上传 PDF 文档后自动解析、分块、向量化并写入 Milvus，之后即可基于文档内容进行问答。
对话模型默认使用 DeepSeek（`deepseek-chat`），向量化默认使用阿里云百炼 `text-embedding-v4`（DeepSeek 官方不提供 Embedding 接口，因此二者分开配置，均可替换为任意 OpenAI 兼容服务）。

---

## 界面预览

<p align="center">
  <img src="public/screenshot-desktop.png" alt="桌面端界面" width="70%" />
</p>
<p align="center">
  <img src="public/screenshot-mobile.png" alt="移动端界面" width="25%" />
</p>

---

## 功能特性

- **文档管理**：浏览器拖拽/点击上传 PDF，自动解析 → 分块 → 向量化 → 入库；支持文档列表、单篇删除、清空知识库
- **知识库问答**：问题向量化 → Milvus 相似度检索 → 拼接上下文 → 大模型生成答案（严格基于文档内容作答）
- **自动建表**：启动时自动检查并创建 Milvus 集合；schema 变更时自动重建
- **前后端分离**：后端只提供 REST 接口，前端是独立的 `web/` 工程（Vue 3 + Vite + TypeScript + Tailwind CSS v4）
- **密钥外置**：大模型相关配置统一放在 `.env`，`application.yml` 中不含任何密钥，可安全提交

---

## 系统架构

```
                       ┌──────────────────────────────┐
用户提问 ──▶ 向量化 ──▶ │  Milvus 相似度检索 (TopK=3)   │ ──▶ 拼接 Prompt ──▶ deepseek-chat ──▶ 回答
                       └──────────────────────────────┘
                                      ▲
PDF 文档 ──▶ PDFBox 解析 ──▶ 文本分块(512字符) ──▶ 向量化 ──▶ 存入 Milvus(带 source 标记)
```

---

## 技术栈

| 组件 | 技术 |
| ---- | ---- |
| 开发框架 | Spring Boot 3.4.13 + Java 17 |
| 大模型 | DeepSeek `deepseek-chat`（对话）、`text-embedding-v4`（1024 维向量） |
| 模型调用 | `com.openai:openai-java` 4.28.0，走 OpenAI 兼容协议（DeepSeek / DashScope） |
| 向量数据库 | Milvus `v2.5.4`（`milvus-sdk-java` 2.4.0） |
| 关系存储 | MySQL 8 + **Spring Data JPA / Hibernate**（用户、会话、对话记录、文档登记表） |
| 文档解析 | Apache PDFBox 2.0.30 |
| API 文档 | Knife4j 4.5.0（Swagger / OpenAPI 3） |
| 前端 | 独立 `web/` 工程：Vue 3 + Vite + TypeScript + Pinia + Vue Router + Tailwind CSS v4（`@tailwindcss/vite`） |
| 图标 | Lucide（CDN UMD + 自定义 `v-icon` 指令） |
| 构建工具 | 后端 Maven / 前端 pnpm |

---

## 快速开始

### 前置条件

1. **JDK 17+**
2. **Docker**（用于运行 Milvus；本项目的 Milvus 容器跑在 WSL 里）
3. **DeepSeek API Key**（对话模型）—— [申请地址](https://platform.deepseek.com/api_keys)
4. **阿里云百炼（DashScope）API Key**（向量化模型）—— [开通地址](https://help.aliyun.com/zh/dashscope/dev/activate-dashscope)
5. **MySQL 8+**（本地 3306，用于存文档登记表；库不存在会自动创建）

### 第一步：启动 Milvus

项目提供了启动脚本 `milvus/run.sh`，采用**单容器 + 内置 etcd + 本地存储**的轻量部署方式，不需要额外起 etcd / MinIO：

```bash
# 在项目根目录执行
bash milvus/run.sh
```

脚本做的事：

| 项 | 值 |
| -- | -- |
| 镜像 | `milvusdb/milvus:v2.5.4` |
| 容器名 | `milvus-standalone` |
| 端口 | `19530`（服务）、`9091`（指标/健康检查）、`2379`（etcd） |
| 数据目录 | `milvus/volumes/milvus`（已加入 `.gitignore`） |
| 环境变量 | `ETCD_USE_EMBED=true`、`COMMON_STORAGETYPE=local`、`DEPLOY_MODE=STANDALONE` |

> **注意**：`v2.5.x` 镜像的 `CMD` 是空的，所以启动命令末尾**必须显式带 `milvus run standalone`**，
> 否则 `tini` 收不到要执行的命令，容器会打印 usage 后直接退出（退出码 1）。

启动后确认健康状态：

```bash
docker ps --filter name=milvus-standalone      # STATUS 应为 Up (healthy)
curl -s http://localhost:9091/healthz          # 期望 OK
```

### 第二步：配置 API Key

**大模型相关配置统一放在项目根目录的 `.env` 里，不要写进 `application.yml`**，避免误提交泄露。

```bash
# 1. 复制模板
cp .env.example .env          # Windows: copy .env.example .env

# 2. 编辑 .env，填入自己的 API Key
```

`.env`（**已被 `.gitignore` 忽略，不会提交**）：

```dotenv
# 对话模型（DeepSeek）
DEEPSEEK_API_KEY=sk-your-deepseek-api-key
DEEPSEEK_BASE_URL=https://api.deepseek.com/v1
DEEPSEEK_MODEL=deepseek-chat

# 向量化模型（DashScope，DeepSeek 不提供 Embedding 接口）
EMBEDDING_API_KEY=sk-your-dashscope-api-key
EMBEDDING_BASE_URL=https://dashscope.aliyuncs.com/compatible-mode/v1
EMBEDDING_MODEL=text-embedding-v4
EMBEDDING_DIMENSIONS=1024
```

`application.yml` 通过 Spring Boot 原生的配置导入能力读取它（无需任何额外依赖）：

```yaml
spring:
  config:
    import: optional:file:.env[.properties]   # optional: 文件不存在也不报错
  servlet:
    multipart:
      max-file-size: 50MB                     # 上传 PDF 大小上限
      max-request-size: 50MB

milvus:
  uri: http://localhost:19530
  token: root:Milvus
  collection-name: pdf_rag_collection
  vector-dim: 1024                            # 必须与 embedding 模型输出维度一致

chat:
  api-key: ${DEEPSEEK_API_KEY:}               # 必填，无默认值
  base-url: ${DEEPSEEK_BASE_URL:https://api.deepseek.com/v1}
  model: ${DEEPSEEK_MODEL:deepseek-chat}

embedding:
  api-key: ${EMBEDDING_API_KEY:${DASHSCOPE_API_KEY:}}   # 必填，两者配一个即可
  base-url: ${EMBEDDING_BASE_URL:https://dashscope.aliyuncs.com/compatible-mode/v1}
  model: ${EMBEDDING_MODEL:text-embedding-v4}
  dimensions: ${EMBEDDING_DIMENSIONS:${milvus.vector-dim}}
```

配置项对照：

| 配置项 | `.env` 变量 | 默认值 |
| ------ | ----------- | ------ |
| `chat.api-key` | `DEEPSEEK_API_KEY` | 无（必填） |
| `chat.base-url` | `DEEPSEEK_BASE_URL` | `https://api.deepseek.com/v1` |
| `chat.model` | `DEEPSEEK_MODEL` | `deepseek-chat` |
| `embedding.api-key` | `EMBEDDING_API_KEY` / `DASHSCOPE_API_KEY` | 无（必填） |
| `embedding.base-url` | `EMBEDDING_BASE_URL` | `https://dashscope.aliyuncs.com/compatible-mode/v1` |
| `embedding.model` | `EMBEDDING_MODEL` | `text-embedding-v4` |
| `embedding.dimensions` | `EMBEDDING_DIMENSIONS` | 与 `milvus.vector-dim` 一致（1024） |

> 取值优先级：系统环境变量 / `.env` > `application.yml` 中的默认值。
> 都没配置时应用启动会直接报错提示，不会带着空 Key 运行。

### 第三步：启动后端

```bash
mvn spring-boot:run
```

后端只提供 `/api/**` 接口，接口文档：**http://localhost:8080/doc.html**（Knife4j）。

### 第四步：启动前端（`web/` 工程）

```bash
cd web
pnpm install
pnpm dev
```

浏览器访问 **http://localhost:5173**。

- 开发环境下 `vite.config.ts` 已配置代理：`/api` → `http://localhost:8080`，无需处理跨域；
- 若后端不在 8080，改 `vite.config.ts` 里的 `server.proxy['/api'].target`，或设置环境变量 `VITE_API_BASE` 指向完整地址；
- 打包：`pnpm build`，产物在 `web/dist/`，可交给 Nginx 托管，并把 `/api` 反向代理到后端。

前端技术栈：Vue 3 + Vite + TypeScript + Pinia + Vue Router + **Tailwind CSS v4**（通过 `@tailwindcss/vite` 插件接入，
主题变量（`primary` 色板、`fade-up` 动画、字体）定义在 `web/src/assets/main.css` 的 `@theme` 中，无需 `tailwind.config.js`）。

---

## 使用说明

首次打开会跳到 `/login`，登录后进入主界面（未登录访问受保护页面会被重定向回登录页）。

### 登录 / 注册

- 登录页可在「登录 / 注册」之间切换；注册只需用户名 + 密码（昵称可选）
- 密码用 BCrypt 哈希存 `sys_user`，接口不返回密码
- 登录态（用户 id/用户名/昵称）保存在浏览器 `localStorage`，刷新页面不会掉登录
- 退出登录在侧边栏底部（移动端在顶栏）

### 智能问答

- 输入问题后回车或点发送
- 输入框上方有一排灰色小字提示（「试试问」），点击可直接发起对应提问
- 回答严格基于已入库文档内容生成，检索不到时模型会说明文档中未提及
- **首条提问会自动创建一个会话**（标题取问题前 30 字），问答会同步写入 `chat_session` / `chat_message`

### 会话历史

- 左侧边栏「会话历史」按最后活跃时间倒序列出当前用户的全部会话
- 点击某条会话即可加载完整对话记录，历史回答下方会标注引用了多少段文档
- 「新对话」清空当前视图，下次提问时创建新会话
- 悬停会话条目右侧的垃圾桶图标可删除该会话（对话记录随外键级联删除，有二次确认）

### 文档管理

- **上传**：点击虚线框选择 PDF，或直接把文件拖进去；上传过程会显示解析状态
- **列表**：展示文件名、分块数、大小、上传时间
- **删除**：删除单篇文档，会同时移除它在 Milvus 中的全部分块
- **清空**：一键清空整个知识库（不可恢复，有二次确认）

---

## API 接口

| 方法 | 路径 | 说明 |
| ---- | ---- | ---- |
| `POST` | `/api/rag/documents` | 上传 PDF（`multipart/form-data`，字段名 `file`），解析并入库 |
| `GET` | `/api/rag/documents` | 已入库文档列表 |
| `DELETE` | `/api/rag/documents/{id}` | 删除指定文档及其全部分块 |
| `DELETE` | `/api/rag/documents` | 清空知识库 |
| `POST` | `/api/rag/chat` | RAG 问答（可选传 `sessionId`，会把问答写入 `chat_message`） |
| `GET` | `/api/rag/import` | 按**服务器本地路径**导入 PDF（兼容旧用法） |
| `POST` | `/api/users/register` | 注册：`{"username","password","nickname"}` |
| `POST` | `/api/users/login` | 登录：`{"username","password"}`，返回用户信息（演示级，不签发 token） |
| `GET` | `/api/users/{id}` | 查询用户 |
| `POST` | `/api/sessions` | 新建会话：`{"userId","title"}` |
| `GET` | `/api/sessions?userId={id}` | 会话列表（按最后活跃时间倒序） |
| `GET` | `/api/sessions/{id}/messages` | 会话内全部消息（时间正序） |
| `DELETE` | `/api/sessions/{id}` | 删除会话（消息级联删除） |

### 示例

上传 PDF：

```bash
curl -X POST -F "file=@D:/docs/manual.pdf;type=application/pdf" \
  http://localhost:8080/api/rag/documents
```

```json
{
  "id": "a81b8c15-49f1-428f-a4ee-4950cbcc19e6",
  "fileName": "manual.pdf",
  "chunkCount": 36,
  "sizeBytes": 1147946,
  "uploadedAt": "2026-09-13T17:50:48.127886800+08:00"
}
```

按本地路径导入（注意参数是**服务器上**的路径）：

```bash
curl "http://localhost:8080/api/rag/import?path=D:/docs/manual.pdf"
```

问答：

```bash
curl -X POST http://localhost:8080/api/rag/chat \
  -H "Content-Type: application/json" \
  -d '{"question":"产品的保修期是多久？"}'
```

带会话记录的问答（先建用户和会话）：

```bash
curl -X POST http://localhost:8080/api/users/register \
  -H "Content-Type: application/json" \
  -d '{"username":"tester","password":"123456","nickname":"测试"}'

curl -X POST http://localhost:8080/api/sessions \
  -H "Content-Type: application/json" \
  -d '{"userId":"<上一步返回的 id>","title":"保修咨询"}'

curl -X POST http://localhost:8080/api/rag/chat \
  -H "Content-Type: application/json" \
  -d '{"question":"保修期多久？","sessionId":"<会话 id>","userId":"<用户 id>"}'
```

回答会连同命中的知识库片段（`refs` 字段，JSON 数组字符串）一起写入 `chat_message`。

---

## RAG 工作流程

### 数据导入阶段

1. **PDF 解析** —— PDFBox 按位置顺序抽取纯文本
2. **文本分块** —— 固定长度 512 字符切分，块之间无重叠
3. **向量化** —— 调用 `text-embedding-v4` 将每个分块转为 1024 维向量
4. **入库** —— 向量、原文、来源文件名一起写入 Milvus；同时在文档登记表记录元数据

### 问答阶段

1. **问题向量化** —— 同样用 `text-embedding-v4`
2. **相似度检索** —— 在 Milvus 中按 COSINE 相似度取 TopK=3 的文本块
3. **Prompt 拼接** —— 把检索到的文档内容与用户问题组进提示词，要求模型不得编造
4. **生成回答** —— 调用 `deepseek-chat` 输出最终答案

---

## 数据模型

### Milvus 集合 `pdf_rag_collection`

| 字段 | 类型 | 说明 |
| ---- | ---- | ---- |
| `id` | Int64 | 主键，`autoID` |
| `text` | VarChar(2000) | 文本分块内容 |
| `source` | VarChar(512) | 来源文件名，用于按文档删除 |
| `vector` | FloatVector(1024) | 文本向量 |

索引：`vector` 字段使用 `AUTOINDEX` + `COSINE` 度量。

> 启动时 `MilvusUtil` 会调用 `describeCollection` 检查 `source` 字段是否存在，
> **schema 不匹配时会自动删除并重建集合**（该集合内的数据会清空，需要重新上传文档）。

### 文档登记表 `rag_document`（MySQL）

Milvus 只能存向量，无法直接回答"有哪些文档"，因此单独在 MySQL 里维护一张登记表：

| 字段 | 类型 | 说明 |
| ---- | ---- | ---- |
| `id` | VARCHAR(64) | 主键，文档 UUID |
| `file_name` | VARCHAR(255) | 原始文件名（带索引，用于同名覆盖） |
| `chunk_count` | INT | 分块数量 |
| `size_bytes` | BIGINT | 原始文件大小（字节） |
| `uploaded_at` | DATETIME(3) | 上传时间（带索引，列表按其倒序） |

- 表结构定义在 `src/main/resources/db/schema.sql`，应用启动时由 `spring.sql.init` 自动执行（`CREATE TABLE IF NOT EXISTS`，可重复启动）。
- 建表由 SQL 脚本统一管理，因此 `spring.jpa.hibernate.ddl-auto=none`（Hibernate 不自动建表）；实体在 `src/main/java/cn/pottercoding/entity/`，通过 Spring Data JPA Repository 访问。
- 连接参数在 `application.yml` 的 `spring.datasource` 下，可用 `MYSQL_URL` / `MYSQL_USERNAME` / `MYSQL_PASSWORD` 覆盖；URL 里带 `createDatabaseIfNotExist=true`，**库不存在会自动创建**（默认库名 `rag`）。

### 用户 / 会话 / 对话记录表

| 表 | 主键 | 关键字段 | 说明 |
| -- | ---- | -------- | ---- |
| `sys_user` | `id` VARCHAR(64) | `username`（唯一）、`password`（BCrypt 哈希）、`nickname`、`enabled` | 用户表；对外不返回密码 |
| `chat_session` | `id` VARCHAR(64) | `user_id`（FK→`sys_user`，级联删除）、`title`、`message_count`、`updated_at` | 会话表；标题取首个提问前 30 字 |
| `chat_message` | `id` VARCHAR(64) | `session_id`（FK→`chat_session`，级联删除）、`user_id`、`role`、`content`、`refs` | 对话记录表；`role` 为 `user`/`assistant`，`refs` 存检索命中的片段 JSON |

- 三张表都在同一个 `schema.sql` 里，跟随应用启动自动创建。
- 密码使用 `spring-security-crypto` 的 BCrypt 加密（未引入完整 Spring Security，无 token 鉴权）。
- 删除会话时，`chat_message` 由外键级联清理。


---

## 项目结构

```
chatgpt-rag-website/
├── milvus/
│   ├── run.sh                     # Milvus 单容器启动脚本
│   ├── embedEtcd.yaml             # 内置 etcd 配置
│   ├── user.yaml                  # Milvus 配置覆盖（默认空）
│   └── volumes/                   # Milvus 数据目录（gitignore）
├── src/main/java/cn/pottercoding/
│   ├── RagDemoApplication.java    # 启动类
│   ├── config/WebConfig.java      # CORS 跨域配置
│   ├── controller/
│   │   ├── RagController.java          # 文档 + 问答接口
│   │   ├── UserController.java         # 注册 / 登录
│   │   └── ChatSessionController.java  # 会话与对话记录
│   ├── model/                          # API 出参 record：DocumentMeta / SysUser / ChatSession / ChatMessage
│   ├── entity/                         # JPA 实体：DocumentEntity / UserEntity / ChatSessionEntity / ChatMessageEntity
│   ├── repository/                     # Spring Data JPA 接口（继承 JpaRepository）
│   │   ├── DocumentRepository.java     # rag_document
│   │   ├── UserRepository.java         # sys_user
│   │   ├── ChatSessionRepository.java  # chat_session
│   │   └── ChatMessageRepository.java  # chat_message
│   ├── service/
│   │   ├── RagService.java             # RAG 核心业务逻辑
│   │   ├── UserService.java            # 注册 / 登录（BCrypt）
│   │   ├── ChatHistoryService.java     # 会话与消息读写
│   │   └── DocumentRegistry.java       # 文档登记表（MySQL 持久化）
│   └── utils/
│       ├── MilvusUtil.java             # Milvus 集合管理 / 写入 / 检索 / 删除
│       ├── PdfReaderUtil.java          # PDF 解析（支持路径与输入流）
│   ├── client/
│   │   ├── ChatClient.java             # 对话模型客户端（默认 DeepSeek）
│   │   └── EmbeddingClient.java        # 向量化客户端（默认 DashScope text-embedding-v4）
│       └── TextSplitterUtil.java       # 文本分块
├── src/main/resources/
│   ├── application.yml            # 应用配置（不含密钥）
│   └── db/schema.sql              # 建表脚本（启动时自动执行）
├── src/test/java/cn/pottercoding/ # 单元测试 + 集成测试（mvn test）
├── web/                           # 前端工程（Vue 3 + Vite + TS + Tailwind v4）
│   ├── src/
│   │   ├── api/                   # http 封装 + users / sessions / rag 接口
│   │   ├── components/            # AppSidebar.vue（含会话历史）/ AppHeader.vue
│   │   ├── views/                 # LoginView / ChatView / DocsView
│   │   ├── stores/                # Pinia：auth / chat / documents / ui
│   │   ├── router/index.ts        # 路由：/login、/chat、/docs（含登录守卫）
│   │   ├── assets/main.css        # Tailwind v4 入口 + @theme 主题
│   │   ├── App.vue                # 布局外壳（登录页整屏 / 其它页带侧边栏）
│   │   └── main.ts
│   ├── vite.config.ts             # 插件（含 @tailwindcss/vite）+ /api 代理
│   └── package.json
├── .env.example                   # 环境变量模板
├── .env                           # 真实密钥（gitignore）
└── pom.xml
```

---

## 测试

```bash
mvn test        # 后端：62 个用例，无需启动 Milvus / MySQL

cd web
pnpm test:unit  # 前端：Vitest 单元/组件测试
pnpm test:e2e   # 前端：Playwright 冒烟测试（首次需 npx playwright install）
```

| 测试类 | 类型 | 覆盖内容 |
| ------ | ---- | -------- |
| `UserServiceTest` | Mockito 单元测试 | 注册参数校验、用户名重复、BCrypt 加密入库、登录成功/密码错误/账号禁用 |
| `ChatHistoryServiceTest` | Mockito 单元测试 | 默认标题、长标题截断、首条提问生成标题、消息数自增、空内容/会话不存在 |
| `RagServiceTest` | Mockito 单元测试 | Prompt 拼接、返回引用片段、带会话时先存提问再存回答、跨用户访问拦截 |
| `DocumentRegistryTest` | Mockito 单元测试 | 实体↔record 映射、按文件名查找、删除与清空 |
| `UserControllerTest` / `ChatSessionControllerTest` | MockMvc | 接口出入参与状态码（200 / 400）、JSON 字段、错误信息透传 |
| `RepositoryIntegrationTest` | `@DataJpaTest` + H2 | JPA 映射真实落库：用户名唯一约束、会话/消息读写、文档排序与删除 |
| `TimeUtilTest` / `TextSplitterUtilTest` | 纯单元测试 | ISO 时间转换、文本分块边界 |

说明：

- 集成测试用 **H2 内存库**（`@DataJpaTest` 默认），建表由 Hibernate `create-drop` 生成，不会碰本地 MySQL；
- Repository 测试显式设置 `spring.sql.init.mode=never`，跳过 MySQL 专有的 `schema.sql`；
- 控制器测试用 `standaloneSetup`，不加载 Spring 容器，也不需要 Milvus / 大模型 Key；
- 类路径上存在 `jackson-dataformat-xml`，测试请求统一带 `Accept: application/json`，避免响应被协商成 XML。

---

## 常见问题

### 上传成功但接口返回 500

多半是 Jackson 版本被锁死导致。Spring Boot 3.4 / Spring Framework 6.2 需要 **Jackson 2.18+**，
如果在 `pom.xml` 中显式指定了 `2.15.x` 之类的旧版本，会抛：

```
java.lang.NoSuchMethodError: 'PropertyName PropertyName.merge(PropertyName, PropertyName)'
```

**解决**：不要显式声明 Jackson 版本，交给 Spring Boot 统一管理（`spring-boot-starter-web` 已自带）。

### 写入 Milvus 报 `rate limit exceeded[rate=0]`

这是 **Milvus 镜像本身的问题**，不是应用或配额配置问题。`milvusdb/milvus:v3.0-beta` 的流式 WAL
producer 限流器初值为 0，导致所有 insert 在写 WAL 阶段就被拒绝。

**解决**：换成稳定版镜像（本项目使用 `milvusdb/milvus:v2.5.4`，见 `milvus/run.sh`）。

### 启动报 `Load collection timeout`

集合元数据与底层存储不一致（例如存储文件丢失），导致 querynode 反复加载失败。
最直接的处理方式是删除该集合让应用重建：

```bash
curl -X POST http://localhost:19530/v2/vectordb/collections/drop \
  -H "Content-Type: application/json" \
  -d '{"collectionName":"pdf_rag_collection"}'
```

然后重启应用，会自动创建新集合（原有文档需重新上传）。

### 启动报「未配置对话模型 / 向量化模型 API Key」

`.env` 缺失或 `DEEPSEEK_API_KEY`、`EMBEDDING_API_KEY`（或 `DASHSCOPE_API_KEY`）为空。按"第二步：配置 API Key"补齐。

### 检索不到刚上传的内容

确认上传返回的 `chunkCount > 0`（PDF 为扫描件/图片时可能解析不出文本），
且 `milvus.vector-dim` 与 `EMBEDDING_MODEL` 的输出维度一致。

---

## 注意事项

- **API Key 安全**：真实 Key 只放 `.env`，该文件已被 `.gitignore` 忽略；`.env.example` 只放占位符可正常提交
- **向量维度**：`milvus.vector-dim`（1024）必须与 embedding 模型输出维度一致；更换模型需同步修改并重建集合
- **同名文件**：重复上传同名 PDF 会先清除旧数据再写入，避免知识库出现重复内容
- **删除语义**：删除文档按 `source`（文件名）过滤删除，会移除该文档的全部分块
- **分块策略**：当前是固定 512 字符、无重叠的简单切分，可按文档类型调整
- **CORS**：`WebConfig` 中已放开跨域，生产环境请收敛为具体域名
