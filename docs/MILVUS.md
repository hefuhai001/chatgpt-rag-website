# Milvus 向量库（MILVUS）

Milvus 单机版（etcd + MinIO + Milvus + Attu）的编排已并入**仓库根目录的 `docker-compose.yml`**，
本文说明服务组成、凭据、数据卷与故障恢复，不再有独立的 compose 与 `.env`。

库 / 集合 / 分区三个概念的含义，以及「多知识库」该怎么设计，见 [MULTI-KB](MULTI-KB.md)。

## 服务组成

| 容器 | 镜像 | 端口 | 作用 |
| ---- | ---- | ---- | ---- |
| `milvus-etcd` | `quay.io/coreos/etcd:v3.5.5` | 内部 2379 | 元数据存储 |
| `milvus-minio` | `quay.io/minio/minio:RELEASE.2025-04-22...` | 9000（API）/ 9001（控制台） | Milvus 的对象存储 |
| `milvus-standalone` | `milvusdb/milvus:v2.5.4` | 19530（gRPC）/ 9091（健康检查） | Milvus 本体 |
| `milvus-attu` | `zilliz/attu:v2.5.10` | 8000 | Web 可视化管理 |

这四个服务没有 profile，属于默认启动项：`docker compose up -d` 就会拉起它们，
应用服务（后端 / 前端）在 `app` profile 里，不会跟着启动。

## 凭据

凭据不写在 compose 文件里，统一来自**仓库根目录的 `.env`**：

| 变量 | 说明 |
| ---- | ---- |
| `MINIO_ROOT_USER` | MinIO 用户名（>= 3 位） |
| `MINIO_ROOT_PASSWORD` | MinIO 密码（>= 8 位） |
| `MILVUS_TOKEN` | 后端连 Milvus 用的凭据，默认 `root:Milvus` |

`milvus-standalone` 连接 MinIO 的 `MINIO_ACCESS_KEY_ID` / `MINIO_SECRET_ACCESS_KEY` 复用上面两个变量，
所以只需在 `.env` 里维护一份，不会出现两边不一致导致的反复重启。

**缺失变量时 `docker compose` 会直接报错退出**，不会退化成弱口令。

## 启动 / 停止

在**仓库根目录**执行：

```bash
docker compose up -d              # 启动 Milvus（开发时只需要这一步）
docker compose ps                 # milvus-standalone 应为 Up (healthy)
docker compose down               # 停止（保留数据卷）
docker compose down -v            # 停止并删除数据卷（清空所有向量数据）
```

健康检查：

```bash
curl -s http://localhost:9091/healthz     # 期望 OK
```

使用 WSL 中的 Docker 时，命令前加 `wsl`：

```bash
wsl docker compose up -d
```

## 数据持久化

| 卷 | 容器内路径 | 内容 |
| -- | ---------- | ---- |
| `milvus_etcd_data` | `/etcd` | 集合/分区等元数据 |
| `milvus_minio_data` | `/minio_data` | Milvus 数据文件（binlog / insert log / 索引） |
| `milvus_milvus_data` | `/var/lib/milvus` | Milvus 运行数据 |

卷名在 compose 里用 `name:` 显式固定，与此前单独部署时的卷名一致，因此合并编排不会丢数据。

> **注意**：`milvus` 服务的卷必须挂到 `/var/lib/milvus`。写成
> `milvus_data:/volumes/milvus:/var/lib/milvus` 这样的三段式会被 Docker 当作
> `卷:目标:模式` 解析，导致数据实际写在容器可写层，容器重建即丢失。

## 重要：不要删除 `a-bucket`

MinIO 里的 **`a-bucket`** 是 Milvus 的默认存储桶（`minio.bucketName`），
Milvus 的所有数据文件都在里面，etcd 只存元数据。

手动删掉该桶会导致：

```
WARN  ["failed to put object"] [bucket=a-bucket] [error="...The specified bucket does not exist"]
ERROR ["Conc pool panicked"]
panic: failed to write files/delta_log/... The specified bucket does not exist
```

`milvus-standalone` 会以退出码 134 崩溃，后端启动时 `MilvusUtil` 初始化失败，
报 `Error creating bean with name 'milvusUtil': Invocation of init method failed`。

**恢复方式**（数据文件已丢失时）：

```bash
docker compose down -v        # 清掉残留的 etcd 元数据与空桶
docker compose up -d          # 重新启动，Milvus 会自动重建 a-bucket 与 schema
```

启动后确认桶已生成：

```bash
docker exec milvus-minio ls /minio_data     # 应能看到 a-bucket
```

然后重启后端，首次使用该知识库（上传文档或发起问答）时 `MilvusUtil.ensureCollection()` 会按登记表
自动重建对应集合，重新上传文档即可。知识库登记还在 `rag_knowledge_base` 表里，不会因为清空 Milvus 而丢失。

> 清空知识库请使用前端「文档管理 → 清空」或 `DELETE /api/rag/documents`，不要动 MinIO。

## 可视化

- Attu：<http://localhost:8000>（连接 `milvus:19530`）
- MinIO 控制台：<http://localhost:9001>（用户名/密码见根目录 `.env`）

Attu 中可查看 `pdf_rag_collection` 的字段（`id` / `text` / `source` / `vector`）与数据量。
