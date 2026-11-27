# 企业智能知识库 · RAG 问答系统

基于 **Spring Boot 3 + DeepSeek + Milvus** 构建的前后端分离 RAG 知识库问答系统。

上传 PDF 后自动解析、分块、向量化并写入 Milvus；之后登录即可基于文档内容问答，对话记录持久化到 MySQL。
对话模型默认 DeepSeek（`deepseek-chat`），向量化默认阿里云百炼 `text-embedding-v4`（DeepSeek 不提供 Embedding 接口，
两者均走 OpenAI 兼容协议，可替换为任意兼容服务）。

---

## 界面预览

<p align="center">
  <img src="docs/images/screenshot-desktop.png" alt="桌面端界面" width="70%" />
</p>
<p align="center">
  <img src="docs/images/screenshot-mobile.png" alt="移动端界面" width="25%" />
</p>

---

## 功能特性

- **用户体系**：注册 / 登录（BCrypt 存储密码），前端路由守卫，登录态保存在浏览器
- **角色与后台**：`sys_role` + `sys_user_role` 多对多角色表，`ADMIN` 可进入 `/admin`；后台支持知识库与文档管理、用户启停与角色分配、角色新增与删除
- **多知识库（后台）**：一个知识库对应 Milvus 的一个集合，可新建 / 改名 / 删除；拖拽或点击上传 PDF，自动解析 → 分块 → 向量化 → 写入所选知识库
- **知识库问答（SSE 流式）**：可多选参与检索的知识库（不选用默认库）→ 问题向量化 → Milvus 检索 TopK=5 并按相似度阈值过滤 → 合并排序 → 拼接上下文 → 大模型生成，答案通过 SSE 逐字推送
- **引用可溯源**：回答下方显示「参考 N 个知识片段」，展开可看来源文件名、COSINE 相似度与原文，N 为真实命中数
- **会话历史**：首问自动建会话，侧边栏按时间倒序列出历史，点击回看完整对话与引用片段
- **自动初始化**：启动时自动建 MySQL 表、自动创建/校验 Milvus 集合
- **配置集中**：所有密钥与数据源配置集中在根目录 `.env`（全项目唯一一份），仓库内不含真实密钥

---

## 项目结构

```
chatgpt-rag-website/
├── backend/          # Spring Boot 3 后端：REST API + RAG 逻辑（详见 backend/README.md）
├── frontend/         # Vue 3 + Vite + TS 前端：登录、问答、文档管理（详见 frontend/README.md）
│   └── nginx.conf    # 容器部署时的 Nginx 配置（SPA 回退 + /api 反代 + SSE 不缓冲）
├── docs/             # 架构 / 检索调优 / 部署 / Milvus 运维文档 + images 截图
├── docker-compose.yml # 唯一编排：基础设施 + 应用 + 打包，靠 profile 区分
├── Makefile          # 一键命令：make dev / make up / make build / make down
├── .env.example      # 唯一配置模板，复制成 .env 后填密钥
├── CONTRIBUTING.md   # 开发约定、提交规范、PR 自查清单
├── .gitignore
└── README.md         # 本文件
```

## 文档索引

| 文档 | 内容 |
| ---- | ---- |
| [docs/RUNNING.md](docs/RUNNING.md) | **本地怎么跑**：环境自检、`.env` 必填项、起 Milvus / 后端 / 前端的完整命令、启动报错对照表 |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | 模块分层、上传与流式问答时序、SSE 事件协议、存储职责、设计取舍与已知边界 |
| [docs/MULTI-KB.md](docs/MULTI-KB.md) | Milvus 库/集合/分区概念对照，多知识库的隔离选型、schema 与元数据设计、改造顺序与坑位 |
| [docs/RAG-TUNING.md](docs/RAG-TUNING.md) | 分块/维度/topK/相似度阈值调优，召回评估方法与常见问题 |
| [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md) | 开发 / 上线 / 打包三种动作、环境变量矩阵、反向代理与 SSE、备份、上线检查与排错 |
| [CONTRIBUTING.md](CONTRIBUTING.md) | 环境与命令、代码约定、测试要求、提交规范、文档同步清单、安全红线 |
| [backend/README.md](backend/README.md) | 后端接口、配置、数据库与 Milvus 结构 |
| [frontend/README.md](frontend/README.md) | 前端结构、样式约定、SSE 与引用展示、测试 |
| [docs/MILVUS.md](docs/MILVUS.md) | Milvus 服务组成、凭据、数据卷与故障恢复 |

三部分相互独立，各自可单独构建/部署，通过 HTTP 接口协作：

```
frontend (5173)  ──/api──▶  backend (8080)  ──▶  Milvus (19530)
                                  │
                                  └──▶  MySQL (3306)  +  DeepSeek / DashScope
```

---

## 技术栈

| 层 | 技术 |
| -- | ---- |
| 前端 | Vue 3 + Vite + TypeScript + Pinia + Vue Router + Tailwind CSS v4 |
| 消息渲染 | `markdown-it` + `DOMPurify`（防 XSS，气泡支持标题/列表/表格/代码块） |
| 后端 | Spring Boot 3.4.13 / Java 17 + Spring Data JPA + MySQL 8 |
| 流式输出 | `SseEmitter`（text/event-stream）+ 前端 `fetch` + `ReadableStream` 手动解析 SSE |
| 向量库 | Milvus 2.5.4（etcd + MinIO + Attu，docker compose） |
| 模型调用 | `openai-java` 4.28.0（DeepSeek 对话 / DashScope 向量化） |
| 文档解析 | Apache PDFBox 2.0.30 |
| 测试 | JUnit 5 + Mockito + MockMvc / Vitest + @vue/test-utils + Playwright |

---

## 快速开始

### 前置条件

1. **JDK 17+**、**Maven**、**Node 22+**、**pnpm**
2. **Docker**（运行 Milvus，WSL 或本机均可）
3. **MySQL 8+**（本地 3306，库不存在会自动创建；也可用 compose 自带的 `mysql` 服务）
4. **API Key**：DeepSeek（对话）、阿里云百炼（向量化）

### 第一步：配置并启动依赖

全项目只有一个配置文件——根目录的 `.env`，本地开发与容器部署都用它：

```bash
cp .env.example .env      # Windows: copy .env.example .env
# 填入 MYSQL_PASSWORD、DEEPSEEK_API_KEY、EMBEDDING_API_KEY、MINIO_ROOT_PASSWORD

docker compose up -d      # 启动 MySQL / etcd / MinIO / Milvus / Attu（应用有 profile，不会启动）
```

> 没有 Docker、或 `mvn spring-boot:run` 报 `无法连接 Milvus ... Connection refused` 时，
> 按 [docs/RUNNING.md](docs/RUNNING.md) 处理：装 Docker 起向量库，或直接改 `.env` 接云 Milvus。

详见 [docs/MILVUS.md](docs/MILVUS.md)（含凭据、健康检查、数据卷说明、故障恢复）。

### 第二步：启动后端

```bash
cd backend
mvn spring-boot:run       # 自动读取 ../.env，无需再复制模板
```

接口文档：<http://localhost:8080/doc.html>。详见 [backend/README.md](backend/README.md)。

### 第三步：启动前端

```bash
cd frontend
pnpm install
pnpm dev
```

浏览器打开 <http://localhost:5173>，注册账号后即可上传文档并提问。
开发环境下 `/api` 已由 Vite 代理到 `http://localhost:8080`。详见 [frontend/README.md](frontend/README.md)。

---

## Docker 部署（开发不冲突，一键上线）

只有**一个** `docker-compose.yml`，靠 profile 区分三种动作，开发与上线互不影响：

| 动作 | 命令 | 启动的服务 |
| ---- | ---- | ---------- |
| 开发 | `docker compose up -d` | MySQL / etcd / MinIO / Milvus / Attu，前后端本地跑 |
| 上线 | `docker compose --profile app up -d` | 上面五个 + 后端 + Nginx 前端 |
| 打包 | `docker compose --profile build run --rm backend-build`<br>`docker compose --profile build run --rm frontend-build` | 只跑构建容器 |

WSL / Linux 上还可以用 Makefile：`make dev`、`make up`、`make build`、`make down`。

一键上线：

```bash
make build                 # 或两条 run --rm 命令，产出 jar 与 dist
make up                    # 或 docker compose --profile app up -d
```

访问 <http://localhost:8081>；后端接口仍可直接访问 <http://localhost:8080>。

| 服务 | 镜像 | 挂载 | 端口 |
| ---- | ---- | ---- | ---- |
| backend | `eclipse-temurin:17-jre` | `backend/target/app.jar` → `/app/app.jar`（只读） | `${BACKEND_PORT}`（默认 8080） |
| frontend | `nginx:1.27-alpine` | `frontend/dist` → `/usr/share/nginx/html`（只读）<br>`frontend/nginx.conf` → `/etc/nginx/conf.d/default.conf`（只读） | `${FRONTEND_PORT}`（默认 8081） |

说明：

- 配置全部来自根目录 `.env`（`env_file: ./.env`）；容器内 `MYSQL_HOST` 被覆盖为 `host.docker.internal`（MySQL 在宿主机），`MILVUS_URI` 被覆盖为 `http://milvus:19530`（同一 compose 网络的服务名）
- `pom.xml` 配置了 `finalName=app` 与 `spring-boot-maven-plugin`，因此产物固定为 `backend/target/app.jar`（可执行 fat jar）
- 改完代码：重新打包后 `docker compose --profile app up -d --force-recreate backend`；前端静态资源无需重建容器（Nginx 直接读挂载目录）
- 首次启动前务必先生成 `frontend/dist` 与 `backend/target/app.jar`，否则 Docker 会把不存在的路径创建成空目录，导致容器启动失败
- `frontend/nginx.conf` 已为 SSE 关闭 `proxy_buffering`，并设置 300s 超时与 60m 上传上限
- 所有容器在 compose 自建的 `rag-net` 网络里，不需要手动 `docker network create`

### 服务器上打包产物（只需 Docker）

服务器不需要安装 JDK / Maven / Node / pnpm，用官方工具镜像在容器里打包，产物写回源码目录：

```bash
docker compose --profile build run --rm backend-build    # → backend/target/app.jar
docker compose --profile build run --rm frontend-build   # → frontend/dist
```

| 服务 | 镜像 | 挂载 | 命令 |
| ---- | ---- | ---- | ---- |
| `backend-build` | `maven:3.9-eclipse-temurin-17` | `./backend` → `/workspace`、卷 `m2-repo` → `/root/.m2` | `mvn -B -DskipTests package` |
| `frontend-build` | `node:22-bookworm-slim` | `./frontend` → `/workspace`、卷 `pnpm-store` → `/pnpm-store` | `npm i -g pnpm@11.25.0 && pnpm install --frozen-lockfile && pnpm build` |

- 依赖缓存在命名卷 `rag-build_m2-repo` / `rag-build_pnpm-store` 中，首次较慢，之后明显加快
- 容器以 root 运行，产物属主为 root；如需当前用户可写：`sudo chown -R "$USER":"$USER" backend/target frontend/dist frontend/node_modules`
- pnpm 版本固定为 `11.25.0`，与 `pnpm-lock.yaml` 对应；升级 pnpm 时同步改这里

---

## 端口一览

| 服务 | 端口 | 说明 |
| ---- | ---- | ---- |
| 前端 dev server | 5173 | `pnpm dev` |
| 前端容器（Nginx） | 8081 | `docker compose --profile app up -d` 后访问，取 `.env` 的 `FRONTEND_PORT` |
| 后端 | 8080 | `mvn spring-boot:run`，接口文档 `/doc.html`；容器端口取 `BACKEND_PORT` |
| MySQL | 3306 | compose 的 `mysql` 服务；与本机已有实例冲突时二选一 |
| Milvus | 19530 / 9091 | gRPC / 健康检查 |
| MinIO | 9000 / 9001 | API / 控制台（凭据见根目录 `.env`） |
| Attu | 8000 | Milvus 可视化管理 |

---

## 测试

```bash
# 后端（69 个用例，不依赖 Milvus / MySQL / Key）
cd backend && mvn test

# 前端单元 / 组件测试（246 个用例）
cd frontend && pnpm test:unit

# 前端 E2E 冒烟（首次需 npx playwright install）
cd frontend && pnpm test:e2e
```

---

## 常见问题

| 现象 | 原因与处理 |
| ---- | ---------- |
| `Access denied ... account is in good standing`（向量化 400） | 阿里云百炼账号欠费/未结清账单（`code: Arrearage`），与模型名无关，充值后重试 |
| `Error creating bean with name 'milvusUtil': Invocation of init method failed` | Milvus 不可用，多数是 MinIO 的 `a-bucket` 被删除，见 [docs/MILVUS.md](docs/MILVUS.md) |
| 上传/问答返回 500，日志有 Jackson `NoSuchMethodError` | 不要显式锁定旧的 Jackson 版本，交给 Spring Boot 管理 |
| 接口返回 XML 而非 JSON | 类路径存在 `jackson-dataformat-xml`，请求带上 `Accept: application/json` |
| 前端页面空白 / 接口 404 | 确认后端已在 8080 启动，或检查 `frontend/vite.config.ts` 的代理目标 |
| 回答没有逐字出现，最后一次性刷出 | 反向代理缓冲了 SSE：Nginx 需在 `/api/` 上设置 `proxy_buffering off`（见 `frontend/README.md`），Vite 开发代理无需配置 |
| 引用数量变少，或某次完全不显示引用 | 检索已按 `MILVUS_SEARCH_SCORE_THRESHOLD`（默认 0.5）过滤，只统计真正命中的片段；相关结果被漏掉时在 `.env` 中调低（如 0.4） |

更多排查细节见各子项目 README。

---

## 配置与密钥

根目录 `.env`（已被 `.gitignore` 忽略）是全项目唯一的配置文件，存放 `DEEPSEEK_*`、`EMBEDDING_*`、
`MYSQL_*`、`MINIO_*`、`MILVUS_*` 以及端口等配置；模板见根目录 `.env.example`，请勿把真实密钥提交到仓库。
本地开发、Docker 打包、线上运行都读这一份，改配置只需改它。
