# 运行说明（本地启动）

本文只讲一件事：**怎么把项目在本机跑起来**，以及启动失败时先看哪里。
部署到服务器见 [DEPLOYMENT.md](DEPLOYMENT.md)，Milvus 容器的运维见 [MILVUS.md](MILVUS.md)。

---

## 一、先看报错：启动失败的真正原因

在 `backend/` 下执行 `mvn spring-boot:run` 报错时，堆栈最里层通常是这一句：

```text
Caused by: java.lang.IllegalStateException: 无法连接 Milvus（uri=http://localhost:19530）。
请先在仓库根目录执行 docker compose up -d 启动向量库，或检查 .env 中的 MILVUS_URI / MILVUS_TOKEN。
原始错误：UNAVAILABLE: io exception
Caused by: java.net.ConnectException: Connection refused ... localhost/[0:0:0:0:0:0:0:1]:19530
```

含义很直接：**后端启动时必须连上 Milvus，而本机 19530 端口没有服务在监听**。
`MilvusUtil.init()` 会在启动阶段做一次连通性探测，连不上就直接让应用启动失败，不会带着残缺依赖继续跑。

排查结论（按当前环境实测）：

| 检查项 | 结果 | 说明 |
| ------ | ---- | ---- |
| JDK / Maven | 通过 | JDK 25 + Maven 3.9.11，`mvn clean compile` 全量编译成功 |
| MySQL 3306 | 通过 | 8.0.45，`.env` 里的账号密码可正常连接，库会自动创建 |
| Milvus 19530 | **失败** | 端口无监听，`Connection refused` |
| Docker | **未安装** | 命令行找不到 `docker`，所以 `docker compose up -d` 无法执行 |

所以修法只有两步：**先让 Milvus 跑起来**，再启动后端。二选一：

1. 装 Docker Desktop，用仓库自带的 `docker-compose.yml` 起 MySQL 与 Milvus（推荐，见第三节）；
2. 不装 Docker，改用云上的 Milvus / Zilliz Cloud，只改 `.env` 两个变量（见第四节）。

---

## 二、运行拓扑与前提

```text
浏览器 ──▶ 前端 Vite 5173 ──/api──▶ 后端 8080 ──▶ Milvus 19530
                                        │
                                        ├──▶ MySQL 3306
                                        └──▶ DeepSeek（对话）/ 阿里云百炼（向量化）
```

| 依赖 | 要求 | 检查命令 |
| ---- | ---- | -------- |
| JDK | 17 及以上（17 / 21 / 25 均可） | `java -version` |
| Maven | 3.8+ | `mvn -version` |
| Node.js | 22.18+ 或 24.12+ | `node -v` |
| pnpm | 11.x（与 `pnpm-lock.yaml` 对齐） | `pnpm -v` |
| MySQL | 8.0+：本机实例，或 compose 自带的 `mysql` 服务（二选一） | `Test-NetConnection localhost -Port 3306` |
| Milvus | 2.4+（compose 里是 2.5.4），19530 可连 | `Test-NetConnection localhost -Port 19530` |
| Docker | 只有「本地起 MySQL / Milvus」才需要 | `docker version` |
| API Key | DeepSeek + 阿里云百炼各一个 | 见下文 `.env` |

> MySQL 与 Milvus 都可以不在本机：把 `.env` 里的地址改成实际可达的地址即可。

---

## 三、方式一：Docker 起 MySQL 与 Milvus，前后端本地跑（推荐开发用）

### 第 0 步：安装并启动 Docker（本机当前没有 Docker）

1. 安装 [Docker Desktop for Windows](https://www.docker.com/products/docker-desktop/)，安装时勾选 **Use WSL 2 based engine**；
2. 安装完成后启动 Docker Desktop，等左下角状态变成 **Engine running**；
3. 新开一个终端验证：

```powershell
docker version
docker compose version
```

两条都能输出版本号才继续。若提示 `docker: command not found` 或 `error during connect`，
说明 Docker Desktop 没装好或没启动，这与项目代码无关。

### 第 1 步：准备 `.env`（只需一次）

仓库根目录已经有一份 `.env`（若没有就从模板复制）。**全项目只改这一个文件**，不要改 `application.yml`。

```powershell
# 在仓库根目录执行；文件已存在时不要覆盖
Copy-Item .env.example .env
```

必须确认下面几项是本机真实值：

```dotenv
# MySQL：本机实例的账号密码
MYSQL_HOST=localhost
MYSQL_PORT=3306
MYSQL_DATABASE=db_chatgpt_rag
MYSQL_USERNAME=root
MYSQL_PASSWORD=你的MySQL密码

# Milvus：本地 Docker 起的实例保持默认
MILVUS_URI=http://localhost:19530
MILVUS_TOKEN=root:Milvus

# Milvus 依赖的 MinIO 凭据（compose 启动时必填，用户名>=3位、密码>=8位）
MINIO_ROOT_USER=rag_minio
MINIO_ROOT_PASSWORD=至少8位的密码

# 对话模型（必填，缺失后端启动即失败）
DEEPSEEK_API_KEY=sk-你的DeepSeekKey
DEEPSEEK_BASE_URL=https://api.deepseek.com/v1
DEEPSEEK_MODEL=deepseek-chat

# 向量化模型（必填，DeepSeek 不提供 Embedding 接口）
EMBEDDING_API_KEY=sk-你的百炼Key
EMBEDDING_BASE_URL=https://dashscope.aliyuncs.com/compatible-mode/v1
EMBEDDING_MODEL=text-embedding-v4
EMBEDDING_DIMENSIONS=1024
```

> `EMBEDDING_DIMENSIONS` 必须与 `milvus.vector-dim`（默认 1024）一致，否则写入向量集合会报维度不匹配。

### 第 2 步：启动依赖（MySQL + Milvus，在仓库根目录执行）

```powershell
cd C:\workspace\java\chatgpt-rag-website
docker compose up -d
```

会启动 `mysql / etcd / minio / milvus / attu` 五个基础设施容器（应用在 `app` profile 里，不会跟着启动）。
其中 `mysql` 容器映射宿主机 `3306`，与本机已运行的 MySQL 冲突时只能留一个（停掉其一，或改 compose 的端口映射）。
首次会拉镜像，视网速需要几分钟；Milvus 自身健康检查 `start_period` 是 90 秒，**头一两次启动慢是正常的**。

等到健康后再启动后端：

```powershell
# 五个容器都应是 running / healthy，重点看 mysql 与 milvus
docker compose ps

# Milvus 健康接口应返回 OK
curl.exe http://localhost:9091/healthz
```

`docker compose ps` 里 `milvus-standalone` 显示 `healthy` 才算就绪。若一直是 `starting`，先等 1~2 分钟；
超过 3 分钟仍不健康，看日志：

```powershell
docker compose logs --tail=100 milvus
```

端口占用一览：

| 服务 | 端口 | 用途 |
| ---- | ---- | ---- |
| Milvus | 19530 | 后端连接的 gRPC 端口 |
| Milvus | 9091 | 健康检查 / 监控 |
| MinIO | 9000 / 9001 | Milvus 的对象存储 / 控制台 |
| Attu | 8000 | Milvus 图形化管理界面 |
| MySQL | 3306 | compose 的 `mysql` 服务；与本机已有 MySQL 冲突时二选一 |

### 第 3 步：启动后端

```powershell
cd C:\workspace\java\chatgpt-rag-website\backend
mvn spring-boot:run
```

- 必须在 `backend/` 下启动：`application.yml` 用 `optional:file:../.env` 读取仓库根目录的配置；
- 启动时会自动建库建表、探测 Milvus、保证默认知识库存在；
- 看到 `Started RagDemoApplication` 即成功，端口 `8080`，接口文档 <http://localhost:8080/doc.html>。

打包成 jar 再跑也可以：

```powershell
mvn -DskipTests package
java -jar target\app.jar
```

### 第 4 步：启动前端

另开一个终端：

```powershell
cd C:\workspace\java\chatgpt-rag-website\frontend
pnpm install
pnpm dev
```

浏览器打开 <http://localhost:5173>，`/api` 已由 Vite 代理到 `http://localhost:8080`。

### 第 5 步：确认能登录

1. 打开 <http://localhost:5173>，注册一个账号；
2. 系统里没有任何管理员时，**最早注册的用户会被自动提升为管理员**，可直接进后台；
3. 登录后上传一份 PDF，再提问；回答带引用即说明「MySQL + Milvus + 两个模型 API」整条链路都通了。

---

## 四、方式二：不装 Docker，接云 Milvus

本机没有 Docker 时，可以完全不跑容器，只把向量库换成云服务（Zilliz Cloud 有免费额度，
或自建 Milvus 暴露公网地址）。改动只在 `.env`：

```dotenv
# 云上 Milvus 的地址（Zilliz Cloud 一般是 https://xxx.zillizcloud.com:443 或 :19530）
MILVUS_URI=https://你的实例地址
# Zilliz Cloud 填 API Key；自建开了鉴权的填 用户名:密码
MILVUS_TOKEN=你的ApiKey或用户名:密码
```

然后照常启动后端与前端即可，第 2 步的 Docker 直接跳过。

注意两点：

- 云端集合的向量维度必须与 `EMBEDDING_DIMENSIONS`（1024）一致；新建知识库时按 1024 建集合；
- 云上实例的鉴权、白名单（IP 放行）没配好时，报错同样是 `UNAVAILABLE` 一类，先用
  `curl.exe -v https://你的实例地址` 确认网络可达。

---

## 五、停止与重启

```powershell
# 只停容器，保留数据卷（下次 up -d 数据还在）
docker compose stop

# 停止并删除容器与网络，保留数据卷
docker compose down

# 危险：连数据卷一起删，Milvus 向量和 MySQL 业务数据都会丢失
# docker compose down -v
```

后端 `Ctrl + C` 停止；令牌存在内存里，后端重启后需要重新登录。

---

## 六、启动报错对照表

| 现象 | 原因 | 处理 |
| ---- | ---- | ---- |
| `无法连接 Milvus ... Connection refused ... :19530` | Milvus 没启动 / 地址不对 | `docker compose up -d` 并等 `healthy`；或改 `MILVUS_URI` 指向可用实例 |
| `docker: command not found` / `error during connect` | 未装 Docker，或 Docker Desktop 没启动 | 安装并启动 Docker Desktop，等 Engine running |
| `Error creating bean with name 'milvusUtil'` 且日志提到 MinIO / bucket | Milvus 起来了但对象存储异常，常见是 `a-bucket` 被删 | 见 [MILVUS.md](MILVUS.md) |
| `未配置对话模型 API Key，请先设置环境变量 DEEPSEEK_API_KEY` | `.env` 缺 `DEEPSEEK_API_KEY`，或启动目录不对读不到 `.env` | 补 key；确认在 `backend/` 下启动 |
| `未配置向量化 API Key` 一类启动失败 | 缺 `EMBEDDING_API_KEY` / `DASHSCOPE_API_KEY` | 两者配一个即可 |
| `Communications link failure` / `Access denied for user` | MySQL 没启动、端口不对、密码错 | 改 `.env` 的 `MYSQL_*`；本机可用 `Test-NetConnection localhost -Port 3306` 验证 |
| `Port 8080 was already in use` | 8080 被别的进程占用 | 结束占用进程：`Get-NetTCPConnection -LocalPort 8080` 找 PID 后 `Stop-Process -Id <PID>` |
| 上传/问答 500，日志 `Access denied ... account is in good standing` | 阿里云百炼欠费 | 充值后重试，与模型名无关 |
| 编译报「找不到符号 log / getXxx」 | Lombok 注解处理没生效 | 用 `mvn clean compile` 重新全量编译；不要用 IDE 的增量编译绕过 |
| 前端起不来，提示 Node 版本不符 | `package.json` 要求 Node `^22.18.0 || >=24.12.0` | 升级 Node（本机 22.22.0 可用） |

---

## 七、命令速查

```powershell
# 一次性：装依赖并起 MySQL / Milvus
cd C:\workspace\java\chatgpt-rag-website
docker compose up -d

# 后端
cd backend
mvn spring-boot:run

# 前端（另开终端）
cd frontend
pnpm install
pnpm dev

# 验证
docker compose ps
curl.exe http://localhost:9091/healthz
start http://localhost:8080/doc.html
start http://localhost:5173
```

测试不需要 Milvus / MySQL / API Key：

```powershell
cd backend && mvn test
cd frontend && pnpm test:unit
```
