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
- **文档管理**：拖拽/点击上传 PDF，自动解析 → 分块 → 向量化 → 入库；支持列表、单篇删除、清空知识库
- **知识库问答（SSE 流式）**：问题向量化 → Milvus 检索 TopK=5 并按相似度阈值过滤 → 拼接上下文 → 大模型生成，答案通过 SSE 逐字推送
- **引用可溯源**：回答下方显示「参考 N 个知识片段」，展开可看来源文件名、COSINE 相似度与原文，N 为真实命中数
- **会话历史**：首问自动建会话，侧边栏按时间倒序列出历史，点击回看完整对话与引用片段
- **自动初始化**：启动时自动建 MySQL 表、自动创建/校验 Milvus 集合
- **密钥外置**：所有密钥与数据源配置集中在 `backend/.env`，仓库内不含真实密钥

---

## 项目结构

```
chatgpt-rag-website/
├── backend/          # Spring Boot 3 后端：REST API + RAG 逻辑（详见 backend/README.md）
├── frontend/         # Vue 3 + Vite + TS 前端：登录、问答、文档管理（详见 frontend/README.md）
├── milvus/           # Milvus 单机部署（docker compose，详见 milvus/README.md）
├── docs/images/      # README 截图
├── .gitignore
└── README.md         # 本文件
```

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
3. **MySQL 8+**（本地 3306，库不存在会自动创建）
4. **API Key**：DeepSeek（对话）、阿里云百炼（向量化）

### 第一步：启动 Milvus

```bash
cd milvus
docker compose up -d
```

详见 [milvus/README.md](milvus/README.md)（含健康检查、数据卷说明、故障恢复）。

### 第二步：启动后端

```bash
cd backend
cp .env.example .env      # Windows: copy .env.example .env
# 填入 DEEPSEEK_API_KEY / EMBEDDING_API_KEY / MYSQL_PASSWORD
mvn spring-boot:run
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

## 端口一览

| 服务 | 端口 | 说明 |
| ---- | ---- | ---- |
| 前端 dev server | 5173 | `pnpm dev` |
| 后端 | 8080 | `mvn spring-boot:run`，接口文档 `/doc.html` |
| MySQL | 3306 | 本地实例 |
| Milvus | 19530 / 9091 | gRPC / 健康检查 |
| MinIO | 9000 / 9001 | API / 控制台（`minioadmin`） |
| Attu | 8000 | Milvus 可视化管理 |

---

## 测试

```bash
# 后端（69 个用例，不依赖 Milvus / MySQL / Key）
cd backend && mvn test

# 前端单元 / 组件测试（50 个用例）
cd frontend && pnpm test:unit

# 前端 E2E 冒烟（首次需 npx playwright install）
cd frontend && pnpm test:e2e
```

---

## 常见问题

| 现象 | 原因与处理 |
| ---- | ---------- |
| `Access denied ... account is in good standing`（向量化 400） | 阿里云百炼账号欠费/未结清账单（`code: Arrearage`），与模型名无关，充值后重试 |
| `Error creating bean with name 'milvusUtil': Invocation of init method failed` | Milvus 不可用，多数是 MinIO 的 `a-bucket` 被删除，见 [milvus/README.md](milvus/README.md) |
| 上传/问答返回 500，日志有 Jackson `NoSuchMethodError` | 不要显式锁定旧的 Jackson 版本，交给 Spring Boot 管理 |
| 接口返回 XML 而非 JSON | 类路径存在 `jackson-dataformat-xml`，请求带上 `Accept: application/json` |
| 前端页面空白 / 接口 404 | 确认后端已在 8080 启动，或检查 `frontend/vite.config.ts` 的代理目标 |
| 回答没有逐字出现，最后一次性刷出 | 反向代理缓冲了 SSE：Nginx 需在 `/api/` 上设置 `proxy_buffering off`（见 `frontend/README.md`），Vite 开发代理无需配置 |
| 引用数量变少，或某次完全不显示引用 | 检索已按 `MILVUS_SEARCH_SCORE_THRESHOLD`（默认 0.5）过滤，只统计真正命中的片段；相关结果被漏掉时在 `.env` 中调低（如 0.4） |

更多排查细节见各子项目 README。

---

## 配置与密钥

`backend/.env`（已被 `.gitignore` 忽略）存放 `DEEPSEEK_*`、`EMBEDDING_*`、`MYSQL_*` 等配置，
模板见 `backend/.env.example`。请勿把真实密钥提交到仓库。
