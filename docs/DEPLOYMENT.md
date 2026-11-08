# 部署手册（DEPLOYMENT）

覆盖三种运行方式、环境变量、更新流程与排错。架构见 [ARCHITECTURE](ARCHITECTURE.md)，
检索参数见 [RAG-TUNING](RAG-TUNING.md)。

## 1. 三种运行方式

| 方式 | 适用场景 | 需要的工具 | 入口 |
| ---- | -------- | ---------- | ---- |
| A. 本地开发 | 改代码、调试 | JDK 17、Maven、Node 22+、pnpm、MySQL、Docker | 5173（Vite） |
| B. 单机 Compose（挂载） | 内网演示 / 单机部署 | Docker + 宿主机 MySQL | 8081（Nginx） |
| C. 服务器构建 + 运行 | 服务器无 JDK / Node | 仅 Docker | 8081（Nginx） |

三个编排文件的职责：

| 文件 | 作用 |
| ---- | ---- |
| `milvus/docker-compose.yml` | 启动 etcd / MinIO / Milvus / Attu，端口 19530、9091、9000、9001、8000 |
| `docker-compose.yml` | 挂载运行后端 `backend/target/app.jar` 与前端 `frontend/dist`，不构建镜像 |
| `docker-compose.build.yml` | 用 Maven / Node 官方镜像在容器内打包，产物写回源码目录 |

## 2. 环境变量

全部从 `backend/.env` 读取（模板 `backend/.env.example`），`.env` 已在 `.gitignore` 中。

| 变量 | 必填 | 默认值 | 说明 |
| ---- | ---- | ------ | ---- |
| `MYSQL_URL` | 否 | `jdbc:mysql://localhost:3306/db_chatgpt_rag?...` | 库不存在会自动创建（`createDatabaseIfNotExist=true`） |
| `MYSQL_USERNAME` / `MYSQL_PASSWORD` | 否 | `root` / 空 | 生产务必改成专用账号 |
| `DEEPSEEK_API_KEY` | **是** | 无 | 缺失时启动报错 |
| `DEEPSEEK_BASE_URL` | 否 | `https://api.deepseek.com/v1` | OpenAI 兼容地址 |
| `DEEPSEEK_MODEL` | 否 | `deepseek-chat` | 需支持 `stream=true` |
| `EMBEDDING_API_KEY`（或 `DASHSCOPE_API_KEY`） | **是** | 无 | 二选一 |
| `EMBEDDING_BASE_URL` | 否 | `https://dashscope.aliyuncs.com/compatible-mode/v1` | — |
| `EMBEDDING_MODEL` | 否 | `text-embedding-v4` | — |
| `EMBEDDING_DIMENSIONS` | 否 | 1024（同 `milvus.vector-dim`） | 改动需重建集合，见 RAG-TUNING |
| `MILVUS_SEARCH_TOP_K` | 否 | 5 | 检索候选数 |
| `MILVUS_SEARCH_SCORE_THRESHOLD` | 否 | 0.5 | COSINE 阈值，0 关闭过滤 |
| `MILVUS_URI` / `MILVUS_TOKEN` | 否 | `http://localhost:19530` / `root:Milvus` | 容器部署时指向宿主机 |

## 3. 方式 A：本地开发

```bash
# 1. 依赖：Milvus
cd milvus && docker network create webnet 2>/dev/null; docker compose up -d
curl -f http://localhost:9091/healthz          # Milvus 就绪

# 2. 后端
cd ../backend
cp .env.example .env      # Windows: copy .env.example .env
mvn spring-boot:run       # http://localhost:8080/doc.html

# 3. 前端
cd ../frontend
pnpm install
pnpm dev                  # http://localhost:5173
```

MySQL 需在宿主机 3306 运行，库不存在会自动创建。

## 4. 方式 B：单机 Compose（挂载运行）

```bash
# 产物
cd backend && mvn -DskipTests package            # backend/target/app.jar
cd ../frontend && pnpm install && pnpm build     # frontend/dist

# 依赖
cd ../milvus && docker compose up -d

# 前后端
cd .. && docker compose up -d
docker compose ps
```

- 访问 <http://localhost:8081>，直接调后端用 <http://localhost:8080>
- 后端容器通过 `host.docker.internal` 访问宿主机 MySQL（3306）与 Milvus（19530）
- 密钥来自 `env_file: ./backend/.env`（文件不存在也能启动，但模型调用会失败）
- **必须先有产物再启动**：路径不存在时 Docker 会创建同名空目录，导致容器启动异常

更新：

```bash
cd backend && mvn -DskipTests package && cd ..
docker compose restart backend

cd frontend && pnpm build && cd ..      # 前端无需重启，Nginx 直接读挂载目录
```

## 5. 方式 C：服务器构建 + 运行（只需 Docker）

```bash
# 打包（容器内完成，服务器不需要 JDK / Maven / Node / pnpm）
docker compose -f docker-compose.build.yml run --rm backend-build
docker compose -f docker-compose.build.yml run --rm frontend-build

# 或并行构建前后端
docker compose -f docker-compose.build.yml up --abort-on-container-exit

# 运行
docker compose up -d
```

- 依赖缓存在命名卷 `rag-build_m2-repo`、`rag-build_pnpm-store`，首次很慢，之后明显加快
- 产物属主是 root：`sudo chown -R "$USER":"$USER" backend/target frontend/dist frontend/node_modules`
- 首次构建需要能访问 Maven Central / npm registry；内网可换成私服并在 `pom.xml` / `.npmrc` 中配置

## 6. 网络与端口

| 服务 | 端口 | 说明 |
| ---- | ---- | ---- |
| 前端容器（Nginx） | 8081 | `docker-compose.yml` 中 `8081:80` |
| 后端 | 8080 | 容器内 8080；SSE 走同一端口 |
| MySQL | 3306 | 宿主机实例（容器通过 `host.docker.internal` 访问） |
| Milvus | 19530 / 9091 | gRPC / 健康检查 |
| MinIO | 9000 / 9001 | 对象存储 API / 控制台 |
| Attu | 8000 | Milvus 可视化管理 |

注意：

- `milvus/docker-compose.yml` 的 `webnet` 是 `external: true`，首次需 `docker network create webnet`
- 若把 MySQL 也容器化，改成 service 名（如 `mysql:3306`）并加入同一 network，不要用 `host.docker.internal`
- 生产环境建议只暴露 Nginx（443），后端与 Milvus 仅内网可达

### HTTPS / 反向代理

`frontend/nginx.conf` 已包含 SPA 回退、`/api` 反代、SSE 关闭缓冲、60m 上传上限。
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
| 用户 / 会话 / 消息 / 文档登记 | MySQL 库（`.env` 中 `MYSQL_URL`） | `mysqldump -u root -p --databases db_chatgpt_rag > backup.sql` |
| 向量与分块 | Milvus 卷 `milvus_milvus_data`、`milvus_etcd_data`、`milvus_minio_data` | 停服务后打包卷目录，或重新上传 PDF 重建 |
| 密钥 | `backend/.env` | 单独保管，不入库不提交 |

> **不要删除 MinIO 的 `a-bucket`**：Milvus 2.5 的持久化数据在 MinIO 里，删桶等于清空知识库，
> 且会导致后端启动时 `milvusUtil` 初始化失败。

## 8. 上线检查清单

- [ ] `.env` 中密钥已配置，且未提交到 Git
- [ ] MySQL 账号不是 root（生产），字符集 `utf8mb4`
- [ ] `docker compose ps` 全部 Up；`curl -f localhost:9091/healthz` 通过
- [ ] 后端日志出现「RAG问答系统启动成功」且无 `milvusUtil` 初始化异常
- [ ] 上传一个 PDF，`GET /api/rag/documents` 能看到 `chunkCount > 0`
- [ ] 提问检查：逐字输出、引用数量非固定、展开能看到来源文件名
- [ ] 反向代理已关闭缓冲；上传大文件不被 413 拦截

## 9. 部署排错

| 现象 | 原因 | 处理 |
| ---- | ---- | ---- |
| 容器起来就退出，日志提示找不到 jar | `backend/target/app.jar` 不存在，Docker 把路径建成了目录 | 先 `mvn -DskipTests package`，删掉空目录后重启 |
| 前端 404 / 白屏 | `frontend/dist` 为空或未构建 | `pnpm build` 后刷新 |
| 后端启动报 `milvusUtil` init 失败 | Milvus 未就绪、MinIO 桶被删 | 先起 Milvus 并等健康检查通过；不要删 `a-bucket` |
| 后端连不上 MySQL | 容器内 `localhost` 指向容器自身 | 用 `host.docker.internal`（已配置）或走同一 network 的 service 名 |
| 回答不是逐字输出 | 代理缓冲 | Nginx 加 `proxy_buffering off`，并确认 `proxy_http_version 1.1` + `Connection ""` |
| 上传 PDF 返回 413 | 网关请求体上限 | `client_max_body_size 60m`（本仓库 nginx 配置已含） |
| 向量化 400 `Arrearage` | 阿里云百炼欠费 | 充值/结清，或换 Embedding 服务 |
| `docker compose` 报 `env_file.required` 不支持 | Compose 版本过低 | 升级到 v2.24+，或把 `env_file` 改成普通列表 |
