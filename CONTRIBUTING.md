# 贡献指南（CONTRIBUTING）

面向要改这个仓库的人。跑起来看 [README](README.md)，设计看 [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)，
部署看 [docs/DEPLOYMENT.md](docs/DEPLOYMENT.md)。

## 1. 环境要求

| 组件 | 版本 | 用途 |
| ---- | ---- | ---- |
| JDK | 17+ | 后端 |
| Maven | 3.8+ | 依赖与打包 |
| Node | `^22.18.0 \|\| >=24.12.0` | 前端（见 `frontend/package.json` 的 engines） |
| pnpm | 11.x（当前锁文件由 11.25.0 生成） | 前端包管理，**不要用 npm/yarn** |
| MySQL | 8+ | 本地 3306 |
| Docker | 任意近期版本 + Compose v2 | 跑 Milvus、容器部署 |

## 2. 首次启动

```bash
# 配置（全项目唯一一份 .env，在仓库根目录）
cp .env.example .env      # Windows: copy .env.example .env

# 依赖（只起 Milvus 等基础设施）
docker compose up -d

# 后端（自动读取 ../.env）
cd backend && mvn spring-boot:run

# 前端
cd ../frontend && pnpm install && pnpm dev
```

根目录 `.env` 必须填 `DEEPSEEK_API_KEY` 与 `EMBEDDING_API_KEY`，否则启动即报错（这是故意的快速失败）。

## 3. 常用命令

### 后端 `backend/`

| 命令 | 作用 |
| ---- | ---- |
| `mvn spring-boot:run` | 本地启动（需 MySQL + Milvus） |
| `mvn test` | 全部单测（69 个用例，不依赖 Milvus / MySQL / API Key） |
| `mvn -Dtest=RagServiceTest test` | 只跑某个测试类 |
| `mvn -DskipTests package` | 打包 → `target/app.jar`（可执行 fat jar） |

### 前端 `frontend/`

| 命令 | 作用 |
| ---- | ---- |
| `pnpm dev` | 开发服务器（5173，`/api` 代理到 8080） |
| `pnpm test:unit` | Vitest 单测 / 组件测试（246 个用例，24 个 spec 文件） |
| `pnpm test:unit:watch` | watch 模式 |
| `pnpm test:e2e` | Playwright 冒烟（首次需 `npx playwright install`） |
| `pnpm lint` | oxlint + eslint（带 `--fix`） |
| `pnpm format` | oxfmt 格式化 `src/` |
| `pnpm build` | 类型检查 + 打包 → `dist/` |

### 容器

| 命令 | 作用 |
| ---- | ---- |
| `docker compose up -d` | 只起基础设施（Milvus 等），开发用 |
| `docker compose --profile app up -d` | 挂载运行前后端（8081） |
| `docker compose --profile build run --rm backend-build` | 容器内打包后端 |
| `docker compose --profile build run --rm frontend-build` | 容器内打包前端 |
| `make dev` / `make up` / `make build` | 以上命令的简写（Linux / macOS / WSL） |

## 4. 代码约定

### 后端

- 分层：`controller` 只做参数校验与协议转换；业务在 `service`；外部调用在 `client`；纯函数在 `utils`
- 事务只写在 `service` 的 `@Transactional` 方法上，`readOnly = true` 用于查询
- 出参用 `model/` 下的 `record`，不要直接把 `entity` 返回给前端
- 4 空格缩进；类名大驼峰，方法/变量小驼峰，常量 `UPPER_SNAKE_CASE`
- 异常策略：参数/归属问题抛 `IllegalArgumentException`（多数由 controller 转 400）；
  外部依赖失败抛 `IllegalStateException` 并附可执行的排查提示（参考 `EmbeddingClient#buildErrorMessage`）
- SSE 相关：新增事件名必须同步更新 `docs/ARCHITECTURE.md` 的事件表与前端 `api/rag.ts` 的解析

### 前端

- 三条硬约定：**组件不发请求、store 不碰 DOM、`api/` 层不碰状态**
- 样式用 Tailwind 工具类；新增主题变量加到 `src/assets/main.css` 的 `@theme`，不要建 `tailwind.config.js`
- 图标统一用 `v-icon` 指令（Lucide），不要额外装图标包
- 代码风格以 `pnpm lint` / `pnpm format` 为准：无分号、单引号、2 空格缩进
- 消息渲染走 `MarkdownMessage`，不要在其他地方直接 `v-html`；新增渲染逻辑必须经过 DOMPurify

## 5. 测试要求

- **新增功能必须带测试**，修 bug 优先补一个能复现的测试
- 后端：Mockito 单测不连真实 Milvus / MySQL / 模型服务；Controller 用 `MockMvcBuilders.standaloneSetup`
  或 `@DataJpaTest` + H2
- 后端命名：`方法_场景_预期`（如 `chatStream_keepsPartialAnswerWhenUpstreamFails`）
- 前端：接口层用 `vi.mock('@/api/...')` 打桩；测试不依赖后端与网络
- SSE / 流式相关改动，至少覆盖：正常分帧、`error` 事件、中断时保留已输出内容

提交前最低要求：

```bash
cd backend && mvn test
cd ../frontend && pnpm lint && pnpm test:unit && pnpm build
```

## 6. 提交与分支

分支：`feat/<简述>`、`fix/<简述>`、`docs/<简述>`、`chore/<简述>`，不要直接往 main 堆提交。

提交信息用 Conventional Commits，scope 取模块名：

```
feat(backend): 问答接口改为 SSE 流式返回
fix(frontend): 流式中断后保留已输出内容
docs(docs): 补充架构与检索调优文档
refactor(rag): 检索结果改为携带来源与相似度
chore(compose): 增加服务器构建用 compose 文件
```

允许的 type：`feat` `fix` `docs` `refactor` `test` `chore` `perf` `style`。
一次提交只做一件事，避免“顺手重构 + 改需求”混在一起。

## 7. PR 自查清单

- [ ] 测试通过（后端 `mvn test`，前端 `pnpm test:unit` + `pnpm build`）
- [ ] 新增/修改的行为有对应测试
- [ ] 没有提交 `.env`、真实密钥、`target/`、`node_modules/`、`dist/`
- [ ] 涉及接口变更时，已同步文档（见第 8 节）
- [ ] 涉及依赖变更时，说明原因并确认没有破坏 Spring Boot 的依赖管理
- [ ] 手动验证过关键路径：登录 → 上传 PDF → 提问 → 展开引用 → 打开历史会话

## 8. 改完要同步的文档

这个仓库有多处引用同一份事实，改动时容易漏。按改动类型对照：

| 改动 | 需要同步 |
| ---- | -------- |
| 新增/修改接口、SSE 事件 | `docs/ARCHITECTURE.md` 事件表、`backend/README.md` API 表、`frontend/src/api/` |
| 新增配置项 / 环境变量 | `application.yml`、根目录 `.env.example`、`backend/README.md` 配置表、`docs/DEPLOYMENT.md` 变量表 |
| 用例数量变化 | 根 `README.md` 测试段、`backend/README.md` 测试段（前端 README 不写数字） |
| 端口 / 部署方式变化 | 根 `README.md` 端口表、`docs/DEPLOYMENT.md` |
| 检索参数默认值变化 | `application.yml`、`docs/RAG-TUNING.md`、`docs/DEPLOYMENT.md` |
| 目录结构变化 | 根 `README.md`、对应子项目 README、`docs/ARCHITECTURE.md` 分层表 |

## 9. 安全与红线

- **绝不提交根目录 `.env`**，也不要把真实 Key 贴进 issue / PR / 截图
- 日志不要打印用户问题原文、文档内容、密钥（调试完记得删）
- 不要把 `spring.jpa.hibernate.ddl-auto` 改成 `update`，建表统一由 `db/schema.sql` 管理
- **不要删除 MinIO 的 `a-bucket`**，那是 Milvus 的持久化数据，删了等于清库
- 不要显式锁定旧版 Jackson（`jackson-*` 2.17 及以下），会与 Spring Boot 3.4 冲突并抛 `NoSuchMethodError`
- 修改 `milvus.vector-dim` 或相似度度量属于破坏性变更，必须清空并重建集合
- 鉴权是单机内存令牌实现（`auth/TokenStore`）：令牌不支持多实例共享、重启即失效，
  生产需换成 JWT 或 Redis；CORS 白名单由 `app.cors.allowed-origins` 控制，禁止填 `*`
- 新增 `/api/**` 接口默认受 `AuthInterceptor` 保护，用户身份用 `@CurrentUserId` 获取，
  不要再从请求体读 `userId`
