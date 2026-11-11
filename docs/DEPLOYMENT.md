# 部署手册（DEPLOYMENT）

覆盖开发 / 上线 / 打包三种用法、环境变量、更新流程与排错。
架构见 [ARCHITECTURE](ARCHITECTURE.md)，检索参数见 [RAG-TUNING](RAG-TUNING.md)。

## 1. 三个动作，一个配置文件

全项目只有**一个** `docker-compose.yml` 和**一个** `.env`，靠 profile 区分用途：

| 场景 | 命令 | 启动的服务 |
| ---- | ---- | ---------- |
| 开发（改代码、调试） | `docker compose up -d` | etcd / MinIO / Milvus / Attu，前后端在本地跑 |
| 上线（单机部署） | `docker compose --profile app up -d` | 上面四个 + 后端 + Nginx 前端 |
| 打包（产出 jar / dist） | `docker compose --profile build run --rm backend-build`<br>`docker compose --profile build run --rm frontend-build` | 只跑构建容器，产物写回源码目录 |

用 Makefile（Linux / macOS / WSL）更短：

```bash
make dev            # 只起 Milvus
make up             # 一键上线
make build          # 一键打包前后端
make down           # 停止
make logs           # 跟踪应用日志
```

Windows 原生 PowerShell 的等价命令：

```powershell
docker compose up -d                                    # 开发
docker compose --profile app up -d                      # 上线
docker compose --profile build run --rm backend-build   # 打包后端
docker compose --profile build run --rm frontend-build  # 打包前端
```

设计要点：

- **基础设施没有 profile**：开发与上线都要它，所以默认就启动
- **应用在 `app` profile**：开发时不会占用 8080 / 8081，和本地 `mvn spring-boot:run` / `pnpm dev` 不冲突
- **构建在 `build` profile**：用 `run --rm` 执行，不会连带启动 Milvus
- 不构建业务镜像，后端挂 `backend/target/app.jar`，前端挂 `frontend/dist`，改完代码重新打包即可生效

## 2. 环境变量

全部配置集中在**仓库根目录的 `.env`**（模板 `.env.example`，已被 `.gitignore` 忽略）。
本地开发、Docker 打包、容器运行读的都是这一份，**改配置只需要改它**。

```bash
cp .env.example .env          # Windows: copy .env.example .env
```

| 变量 | 必填 | 默认值 | 说明 |
| ---- | ---- | ------ | ---- |
| `TZ` | 否 | `Asia/Shanghai` | 容器时区 |
| `BACKEND_PORT` / `FRONTEND_PORT` | 否 | `8080` / `8081` | 容器对宿主机暴露的端口 |
| `MYSQL_HOST` / `MYSQL_PORT` / `MYSQL_DATABASE` | 否 | `localhost` / `3306` / `db_chatgpt_rag` | 容器部署时 `MYSQL_HOST` 被自动覆盖为 `host.docker.internal` |
| `MYSQL_USERNAME` / `MYSQL_PASSWORD` | 否 | `root` / 空 | 生产务必改成专用账号 |
| `MYSQL_URL` | 否 | 由上面几项拼装 | 整串覆盖入口，一般不用配 |
| `DEEPSEEK_API_KEY` | **是** | 无 | 缺失时模型调用失败 |
| `DEEPSEEK_BASE_URL` / `DEEPSEEK_MODEL` | 否 | `https://api.deepseek.com/v1` / `deepseek-chat` | OpenAI 兼容地址与模型名 |
| `EMBEDDING_API_KEY`（或 `DASHSCOPE_API_KEY`） | **是** | 无 | 二选一 |
| `EMBEDDING_BASE_URL` / `EMBEDDING_MODEL` | 否 | 百炼兼容地址 / `text-embedding-v4` | — |
| `EMBEDDING_DIMENSIONS` | 否 | `1024` | 与 `milvus.vector-dim` 一致；改动需重建集合，见 RAG-TUNING |
| `MILVUS_URI` | 否 | `http://localhost:19530` | 容器内被覆盖为 `http://milvus:19530` |
| `MILVUS_TOKEN` | 否 | `root:Milvus` | Milvus 出厂默认凭据，生产需开启鉴权后覆盖 |
| `MINIO_ROOT_USER` / `MINIO_ROOT_PASSWORD` | **是** | 无 | MinIO 凭据，用户名 >= 3 位、密码 >= 8 位；缺失时 compose 直接报错 |
| `RAG_CHUNK_SIZE_TOKENS` / `RAG_CHUNK_OVERLAP_RATIO` | 否 | `400` / `0.12` | 分块参数，改后需重新上传文档 |
| `MILVUS_SEARCH_TOP_K` / `MILVUS_SEARCH_SCORE_THRESHOLD` | 否 | `5` / `0.5` | 检索候选数与 COSINE 阈值，0 关闭过滤 |
| `AUTH_TOKEN_TTL_MINUTES` | 否 | `720` | 登录令牌有效期 |
| `CORS_ALLOWED_ORIGINS` | 否 | `http://localhost:5173,http://localhost:8081` | 逗号分隔；仅前后端分域名时需要改，禁止 `*` |

主机名类的变量不用手改：本地开发走 `localhost`，容器内由 compose 覆盖成 `host.docker.internal`（MySQL）
或 `milvus`（Milvus 走同一网络的服务名）。

## 3. 开发模式

```bash
# 1. 配置（只需一次）
cp .env.example .env      # Windows: copy .env.example .env，填入 MYSQL_PASSWORD 与两个 API Key

# 2. 只启动依赖
docker compose up -d
curl -f http://localhost:9091/healthz     # Milvus 就绪

# 3. 后端（读到的是仓库根目录的 .env）
cd backend && mvn spring-boot:run          # http://localhost:8080/doc.html

# 4. 前端
cd frontend && pnpm install && pnpm dev    # http://localhost:5173
```

MySQL 需在宿主机 3306 运行，库不存在会自动创建。

## 4. 上线模式

```bash
# 1. 打包产物（在容器内完成，宿主机不需要 JDK / Maven / Node / pnpm）
docker compose --profile build run --rm backend-build    # → backend/target/app.jar
docker compose --profile build run --rm frontend-build   # → frontend/dist

# 2. 一键启动全栈
docker compose --profile app up -d
docker compose --profile app ps
```

- 访问 <http://localhost:8081>（端口取 `.env` 的 `FRONTEND_PORT`）
- 后端容器通过 `host.docker.internal` 访问宿主机 MySQL，通过服务名 `milvus` 访问 Milvus
- 配置由 `env_file: ./.env` 注入，与本地开发用的是同一个文件
- **必须先有产物再启动**：路径不存在时 Docker 会创建同名空目录，导致容器启动异常

更新代码：

```bash
make build                                    # 或两条 run --rm 命令
docker compose --profile app up -d --force-recreate backend
# 前端静态资源无需重建容器，Nginx 直接读挂载目录
```

## 5. 在只有 Docker 的服务器上打包

即第 4 节的第 1 步，无需安装 JDK / Maven / Node / pnpm：

```bash
docker compose --profile build run --rm backend-build
docker compose --profile build run --rm frontend-build
```

- 依赖缓存在命名卷 `rag-build_m2-repo`、`rag-build_pnpm-store`，首次很慢，之后明显加快
- 产物属主是 root：`sudo chown -R "$USER":"$USER" backend/target frontend/dist frontend/node_modules`
- 首次构建需要能访问 Maven Central / npm registry；内网可换成私服并在 `pom.xml` / `.npmrc` 中配置

## 6. 网络与端口

| 服务 | 端口 | 说明 |
| ---- | ---- | ---- |
| 前端容器（Nginx） | `${FRONTEND_PORT}`（默认 8081） | `docker compose --profile app up -d` 后访问 |
| 后端 | `${BACKEND_PORT}`（默认 8080） | 容器内 8080；SSE 走同一端口 |
| MySQL | 3306 | 宿主机实例（容器通过 `host.docker.internal` 访问） |
| Milvus | 19530 / 9091 | gRPC / 健康检查 |
| MinIO | 9000 / 9001 | 对象存储 API / 控制台 |
| Attu | 8000 | Milvus 可视化管理 |

- 所有容器在 `rag-net` 这个 compose 自建网络里，不再需要手动 `docker network create`
- 若把 MySQL 也容器化，加进 `rag-net` 并把 `MYSQL_HOST` 改成 `mysql` 服务名，不要用 `host.docker.internal`
- 生产环境建议只暴露 Nginx（443），后端与 Milvus 仅内网可达

### HTTPS / 反向代理

`frontend/nginx.conf` 已包含 SPA 回退、`/api` 反代到 `backend:8080`、SSE 关闭缓冲、60m 上传上限。
在容器外再套一层网关时，同样必须关闭响应缓冲，否则流式回答会“攒一批再刷出”：

```nginx
location /api/ {
    proxy_pass http://127.0.0.1:8081;
    proxy_http_version 1.1;
    proxy_set_header Connection "";
    proxy_buffering off;     # SSE 关键
    proxy_read_timeout 300s;
}
```

## 7. 数据与备份

| 数据 | 位置 | 备份方式 |
| ---- | ---- | -------- |
| 用户 / 会话 / 消息 / 文档登记 | MySQL 库（`.env` 中 `MYSQL_DATABASE`） | `mysqldump -u root -p --databases db_chatgpt_rag > backup.sql` |
| 向量与分块 | 卷 `milvus_milvus_data`、`milvus_etcd_data`、`milvus_minio_data` | 停服务后打包卷目录，或重新上传 PDF 重建 |
| 密钥 | 根目录 `.env` | 单独保管，不入库不提交 |

> **不要删除 MinIO 的 `a-bucket`**：Milvus 2.5 的持久化数据在 MinIO 里，删桶等于清空知识库，
> 且会导致后端启动时 `milvusUtil` 初始化失败。

## 8. 上线检查清单

- [ ] 根目录 `.env` 已配置，且未提交到 Git
- [ ] `MINIO_ROOT_PASSWORD` 已从模板默认值改成强口令
- [ ] MySQL 账号不是 root（生产），字符集 `utf8mb4`
- [ ] `docker compose --profile app ps` 全部 Up；`curl -f localhost:9091/healthz` 通过
- [ ] 后端日志出现「RAG问答系统启动成功」且无 `milvusUtil` 初始化异常
- [ ] 至少有一个管理员：首个注册用户自动获得 `ADMIN`，升级场景由启动日志 `已将最早注册的用户 [xxx] 提升为管理员` 确认；否则后台无人可进
- [ ] 用管理员登录，`/admin` 能上传 PDF，`GET /api/rag/documents` 能看到 `chunkCount > 0`
- [ ] 用普通账号访问 `/api/admin/users` 返回 403
- [ ] 提问检查：逐字输出、引用数量非固定、展开能看到来源文件名
- [ ] 反向代理已关闭缓冲；上传大文件不被 413 拦截

## 9. 部署排错

| 现象 | 原因 | 处理 |
| ---- | ---- | ---- |
| `docker compose` 报 `required variable MINIO_ROOT_USER is missing` | 根目录没有 `.env` | `cp .env.example .env` |
| 容器起来就退出，日志提示找不到 jar | `backend/target/app.jar` 不存在，Docker 把路径建成了目录 | 先 `make build`，删掉空目录后重启 |
| 前端 404 / 白屏 | `frontend/dist` 为空或未构建 | `make build` 后刷新 |
| 后端启动报 `milvusUtil` init 失败 | Milvus 未就绪、MinIO 桶被删 | 先起 Milvus 并等健康检查通过；不要删 `a-bucket` |
| 后端连不上 MySQL | 容器内 `localhost` 指向容器自身 | 确认 compose 里的 `MYSQL_HOST: host.docker.internal` 未被覆盖 |
| 回答不是逐字输出 | 代理缓冲 | Nginx 加 `proxy_buffering off`，并确认 `proxy_http_version 1.1` + `Connection ""` |
| 上传 PDF 返回 413 | 网关请求体上限 | `client_max_body_size 60m`（本仓库 nginx 配置已含） |
| 向量化 400 `Arrearage` | 阿里云百炼欠费 | 充值/结清，或换 Embedding 服务 |
| 改了 `.env` 但容器没生效 | 容器只在创建时读取环境变量 | `docker compose --profile app up -d --force-recreate` |
