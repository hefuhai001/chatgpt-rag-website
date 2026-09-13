# RAG Demo - 企业智能知识库问答系统

基于 **Spring Boot 3 + Spring AI + Milvus + 通义千问 (Qwen)** 构建的 RAG（检索增强生成）智能问答系统。

## 系统架构

```
用户提问 ──▶ 通义千问 Embedding ──▶ Milvus 向量检索 ──▶ 拼接 Prompt ──▶ 通义千问 LLM ──▶ 回答
                                            ▲
PDF文档 ──▶ PDFBox 解析 ──▶ 文本分块 ──▶ 通义千问 Embedding ──▶ 存入 Milvus
```

## 技术栈

| 组件                 | 技术                                                         |
| -------------------- | ------------------------------------------------------------ |
| **开发框架**         | Spring Boot 3.4.13 + Java 17                                 |
| **大模型**           | 通义千问 (qwen-plus / text-embedding-v3) — 通过阿里云 Dashscope API |
| **向量数据库**       | Milvus 2.x（存储文档向量，支持语义检索）                     |
| **文档解析**         | Apache PDFBox 2.0.30（解析 PDF 为纯文本）                    |
| **API 文档**         | Knife4j 4.5.0（基于 Swagger/OpenAPI 3）                      |
| **前端界面**         | 静态 HTML 页面，内置聊天 UI                                  |
| **构建工具**         | Maven                                                        |

## 快速开始

### 前置条件

1. **JDK 17+**
2. **Milvus 向量数据库**（安装见下方）
3. **阿里云通义千问 API Key**（[开通 Dashscope](https://help.aliyun.com/zh/dashscope/dev/activate-dashscope)）

### 安装 Milvus

Milvus 是一个高性能向量数据库，用于存储文档嵌入向量和语义检索。

- **官方安装文档**：[Milvus 安装指南](https://milvus-io.github.io/milvus-docs/v2.3.0/install-milvus.html)
- **推荐方式**：使用 Docker Compose 快速部署

```bash
# 下载 docker-compose.yml
wget https://github.com/milvus-io/milvus/releases/download/v2.3.0/milvus-standalone-docker-compose.yml -O docker-compose.yml

# 启动 Milvus
docker-compose up -d
```

### 配置

**大模型相关密钥统一放在项目根目录的 `.env` 文件里，不要写进 `application.yml`**，避免误提交泄露。

```bash
# 1. 复制模板
cp .env.example .env        # Windows: copy .env.example .env

# 2. 编辑 .env，填入自己的 API Key
```

`.env`（**已被 `.gitignore` 忽略，不会提交**）：

```dotenv
DASHSCOPE_API_KEY=sk-your-dashscope-api-key
DASHSCOPE_BASE_URL=https://dashscope.aliyuncs.com/compatible-mode/v1
DASHSCOPE_LLM_MODEL=qwen-plus
DASHSCOPE_EMBEDDING_MODEL=text-embedding-v4
```

`application.yml` 中**不含任何密钥**，只保留占位符与默认值，可以安全提交：

```yaml
spring:
  config:
    # 把 .env 当作 properties 文件导入；optional: 表示文件不存在也不报错
    import: optional:file:.env[.properties]

dashscope:
  api-key: ${DASHSCOPE_API_KEY:}   # 必填，无默认值
  base-url: ${DASHSCOPE_BASE_URL:https://dashscope.aliyuncs.com/compatible-mode/v1}
  llm-model: ${DASHSCOPE_LLM_MODEL:qwen-plus}
  embedding-model: ${DASHSCOPE_EMBEDDING_MODEL:text-embedding-v4}
```

配置项与默认值：

| 配置项 | `.env` 变量 | 默认值 |
| ------ | ----------- | ------ |
| `dashscope.api-key` | `DASHSCOPE_API_KEY` | 无（必填） |
| `dashscope.base-url` | `DASHSCOPE_BASE_URL` | `https://dashscope.aliyuncs.com/compatible-mode/v1` |
| `dashscope.llm-model` | `DASHSCOPE_LLM_MODEL` | `qwen-plus` |
| `dashscope.embedding-model` | `DASHSCOPE_EMBEDDING_MODEL` | `text-embedding-v4` |

> 取值优先级：系统环境变量 / `.env` > `application.yml` 里的默认值。
> 都不配置时应用启动会直接报错提示，避免带着空 Key 运行。

### 启动

```bash
# 编译运行
mvn spring-boot:run
```

启动后访问：**http://localhost:8080** 即可看到聊天界面。

## API 接口

### 1. 导入 PDF 文档

将 PDF 文档解析、向量化后存入 Milvus 知识库。

```
GET /api/rag/import?path=D:/docs/your-document.pdf
```

| 参数 | 类型 | 说明 |
| ---- | ---- | ---- |
| path | String | PDF 文件本地绝对路径 |

### 2. RAG 问答

基于已导入的知识库进行问答。

```
POST /api/rag/chat
Content-Type: application/json

{
    "question": "产品的保修期是多久？"
}
```

## RAG 工作流程

### 数据导入阶段

1. **PDF 解析** — 使用 PDFBox 将 PDF 文档读取为纯文本
2. **文本分块** — 按固定长度（512 字符）对文本进行切分
3. **向量化** — 调用通义千问 `text-embedding-v3` 模型将每个文本块转为 1024 维向量
4. **存入 Milvus** — 将向量及原始文本存入 Milvus 集合

### 问答阶段

1. **问题向量化** — 将用户问题转为向量
2. **向量检索** — 在 Milvus 中检索与问题最相似的 Top-K 文本块
3. **Prompt 拼接** — 将检索到的文档上下文与问题组装成提示词
4. **LLM 生成** — 调用通义千问 (`qwen-plus`) 生成最终回答，确保答案基于提供的文档内容

## 项目结构

```
rag-demo/
├── src/main/java/cn/pottercoding/
│   ├── RagDemoApplication.java    # 启动类
│   ├── config/
│   │   └── WebConfig.java         # CORS 跨域配置
│   ├── controller/
│   │   └── RagController.java     # REST API 接口
│   ├── service/
│   │   └── RagService.java        # RAG 核心业务逻辑
│   └── utils/
│       ├── MilvusUtil.java        # Milvus 向量数据库操作
│       ├── PdfReaderUtil.java     # PDF 文件解析
│       ├── QianWenUtil.java       # 通义千问 LLM & Embedding
│       └── TextSplitterUtil.java  # 文本分块工具
├── src/main/resources/
│   ├── application.yml            # 应用配置
│   └── static/
│       └── index.html             # 聊天界面
└── pom.xml                        # Maven 依赖配置
```

## 注意事项

- **API Key 安全**：生产环境中请勿将 API Key 硬编码在代码中，建议通过环境变量或配置中心管理
- **Milvus 集合**：系统启动时会自动检查并创建 Milvus 集合，无需手动操作
- **向量维度**：Milvus 集合的向量维度（1024）需与 Embedding 模型输出维度一致
- **文本分块**：当前采用固定长度分块（512 字符），可根据文档类型调整分块大小和重叠策略
- **CORS 配置**：已开启跨域支持，方便前端开发和调试