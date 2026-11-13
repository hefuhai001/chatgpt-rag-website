# 企业智能知识库 · 前端（frontend）

RAG 知识库问答系统的前端工程，后端为同级目录 `../backend` 下的 Spring Boot 服务（只提供 `/api/**` 接口）。

- **登录 / 注册**：用户名密码登录（BCrypt 存储），登录态存 `localStorage`，路由守卫拦截未登录访问
- **智能问答**：输入问题 → 后端检索 Milvus + 大模型生成 → **SSE 流式逐字展示**答案；首条提问自动创建会话
- **知识库检索范围**：输入框上方可多选参与检索的知识库（不选 = 默认知识库），多库结果由后端合并排序
- **引用溯源**：回答下方「参考 N 个知识片段」可展开，查看来源文件名、COSINE 相似度与片段原文
- **会话历史**：侧边栏列出历史会话，点击加载完整对话记录，支持删除会话
- **后台管理**（需 `ADMIN` 角色）：`/admin` 下三个面板——知识库文档（新建/改名/删除知识库，上传/删除/清空文档）、用户（启停/分配角色）、角色（新增/改名/删除）
- **菜单按角色生成**：普通用户只看到「智能问答」，管理员额外看到「后台管理」

## 技术栈

| 类别 | 技术 |
| ---- | ---- |
| 框架 | Vue 3（`<script setup>` + TypeScript） |
| 构建 | Vite 8 |
| 路由 | Vue Router（`/login`、`/chat`、`/admin`，含登录与管理员守卫） |
| 状态 | Pinia（`auth`、`chat`、`documents`、`ui` 四个 store） |
| 样式 | Tailwind CSS v4，通过 `@tailwindcss/vite` 插件接入 |
| Markdown | `markdown-it` 渲染 + `DOMPurify` 净化（消息气泡，见 `src/utils/markdown.ts`） |
| 图标 | Lucide（CDN UMD + 自定义 `v-icon` 指令，无需 npm 依赖） |
| 包管理 | pnpm |
| 测试 | Vitest + `@vue/test-utils` + jsdom（单元/组件）、Playwright（`e2e/`） |

## 快速开始

```bash
pnpm install
pnpm dev          # http://localhost:5173
```

开发前请先启动后端（同级目录 `../backend`）：

```bash
cd ../backend
mvn spring-boot:run    # http://localhost:8080
```

### 接口地址与代理

开发环境通过 Vite 代理把 `/api` 转发到后端，页面里只用相对路径，因此不存在跨域问题：

```ts
// vite.config.ts
server: {
  port: 5173,
  proxy: {
    '/api': { target: 'http://localhost:8080', changeOrigin: true },
  },
}
```

后端不在 `8080` 时，改上面的 `target`，或设置环境变量 `VITE_API_BASE` 指向完整地址（如 `http://192.168.1.10:8080/api`）。

## 目录结构

```
frontend/
├── index.html                  # HTML 模板：标题、Lucide CDN、body 基础类
├── vite.config.ts              # 插件（含 @tailwindcss/vite）与 /api 代理
└── src/
    ├── main.ts                 # 挂载应用 + 注册 v-icon 指令
    ├── App.vue                 # 布局外壳：登录页整屏 / 其它页侧边栏 + 顶栏 + RouterView
    ├── assets/main.css         # Tailwind 入口 + @theme 主题变量
    ├── router/index.ts         # /login、/chat（用户端）、/admin（需 ADMIN 角色）
    ├── api/
    │   ├── http.ts             # fetch 封装（JSON / 表单 / 纯文本 / SSE / PUT / DELETE，统一错误提示）
    │   ├── rag.ts              # 文档只读列表 + streamChat（解析 SSE 事件）
    │   ├── users.ts            # 登录 / 注册 / 用户查询
    │   ├── sessions.ts         # 会话列表、消息记录、删除会话
    │   └── admin.ts            # 管理端：文档、用户、角色
    ├── stores/
    │   ├── auth.ts             # 登录态（localStorage 持久化）+ isAdmin
    │   ├── chat.ts             # 消息、当前会话、会话列表、发送（流式追加 + revision + refs 解析）
    │   ├── documents.ts        # 文档只读列表、分块总数、加载状态
    │   └── ui.ts               # 移动端侧边栏抽屉开关
    ├── components/
    │   ├── AppSidebar.vue      # 侧边栏（导航按角色动态生成、会话历史、知识库统计、用户/退出）
    │   ├── AppHeader.vue       # 顶栏（移动端菜单与退出、桌面端标题）
    │   ├── MarkdownMessage.vue # 消息气泡内的 Markdown 渲染（含用户/助手两套配色）
    │   └── admin/
    │       ├── AdminDocumentsPanel.vue # 文档上传/列表/删除/清空
    │       ├── AdminUsersPanel.vue     # 用户列表、启停、角色分配
    │       └── AdminRolesPanel.vue     # 角色列表、新增、改名、删除
    ├── utils/
    │   └── markdown.ts         # markdown-it 配置 + DOMPurify 净化（外链新窗口）
    └── views/
        ├── LoginView.vue       # 登录 / 注册
        ├── ChatView.vue        # 问答页
        └── AdminView.vue       # 后台管理（三个面板切换）
```

## 样式约定（Tailwind v4）

项目**没有 `tailwind.config.js`**，主题全部写在 `src/assets/main.css` 的 `@theme` 中：

```css
@import 'tailwindcss';

@theme {
  --color-primary-500: #1f6fb8;                    /* 企业商务蓝，primary 50~900 完整色板 */
  --color-navy-900: #0a1f38;                       /* 侧边栏等深色区块 */
  --font-sans: 'PingFang SC', 'Microsoft YaHei', ...;
  --animate-fade-up: fade-up 0.28s ease-out both;  /* → animate-fade-up */
  @keyframes fade-up { ... }
}
```

新增设计变量（颜色、字体、动画）都加到 `@theme` 里，Tailwind 会自动生成对应工具类。
`primary` 主色用 `bg-primary-500` / `text-primary-700` 这类类名，动画用 `animate-fade-up`。

配色方案（企业商务蓝）：

| 用途 | 取值 | 说明 |
| ---- | ---- | ---- |
| 主色 | `primary-500` `#1f6fb8` | 按钮、选中态、强调文字；白字对比度约 5.1:1，满足 WCAG AA |
| 主色深 | `primary-600/700` `#195b98` / `#164a7b` | hover、渐变深端、链接 |
| 主色浅 | `primary-50/100` `#f2f7fd` / `#e3eefb` | 卡片底、标签底、hover 背景 |
| 侧边栏 | `navy-800/900` `#0e2c4c` / `#0a1f38` | 与主色同族的海军蓝，比中性灰黑更有商务辨识度 |
| 中性色 | `slate-50` ~ `slate-800` | 页面底色、边框、正文；本身带蓝调，与主色协调 |
| 语义色 | `rose`（危险）/ `amber`（内置角色标记） | 与主色相互独立，保持警示语义 |

### 图标

`index.html` 引入 Lucide UMD，`main.ts` 注册全局指令：

```vue
<span v-icon="'bot'" class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full"></span>
```

## 流式问答（SSE）

`EventSource` 只支持 GET，因此问答用 `fetch` + `ReadableStream` 手动解析 SSE：

```ts
// api/http.ts：通用 SSE 请求，按空行切帧，兼容 \r\n 与跨块粘包
postEventStream(path, body, (event) => { ... })

// api/rag.ts：业务封装
await streamChat(question, {
  onDelta: (text) => { /* 追加到气泡 */ },
  onDone: ({ refs }) => { /* refs: {source, score, text}[] */ },
}, { sessionId })  // 用户身份由 Authorization 头决定，不再传 userId
```

后端事件流为 `start → delta(多次) → done`，异常时以 `error` 结尾并携带 `message`。
`done.refs` 是**经过相似度阈值过滤**的真实命中片段（`source` / `score` / `text`），数量即界面上的 N。

`stores/chat.ts` 先插入 `{ loading: true, streaming: true }` 的占位气泡，收到首个 `delta` 后转为逐字追加；
`revision` 每次追加自增，`ChatView` 监听它自动滚到底部；气泡末尾的闪烁光标由 `.md-body-streaming` 的 CSS 实现。

### 引用展示

`ChatView` 在机器人气泡底部渲染「参考 N 个知识片段」，点击展开 `refs` 列表：来源文件名、`score.toFixed(2)` 与原文。
历史消息的 `refs` 存于 `chat_message.refs`，`stores/chat.ts` 的 `parseRefs()` 同时兼容：

- 新格式：`[{"source":"x.pdf","score":0.87,"text":"..."}]`
- 旧格式：`["片段A","片段B"]`（来源为空、相似度按 0 处理）

## 构建与部署

```bash
pnpm build        # 类型检查 + 打包，产物在 dist/
pnpm preview      # 本地预览构建产物
```

Nginx 部署示例（静态资源 + API 反代）：

```nginx
server {
    listen 80;
    root /usr/share/nginx/html;          # 指向 frontend/dist

    location / {
        try_files $uri $uri/ /index.html;   # history 路由回退
    }

    location /api/ {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_http_version 1.1;
        proxy_buffering off;                # SSE 必须关闭缓冲，否则会攒够一批才下发
        proxy_read_timeout 300s;            # 问答/入库耗时较长
    }
}
```

### 容器部署（挂载 dist）

仓库根目录的 `docker-compose.yml` 用 `nginx:1.27-alpine` 直接挂载 `frontend/dist` 与 `frontend/nginx.conf`：

```bash
pnpm build                              # 先产出 dist/
cd .. && docker compose --profile app up -d
# http://localhost:8081（端口取根目录 .env 的 FRONTEND_PORT）
```

服务器上没有 Node 时，可在容器里打包（无需安装 Node / pnpm，在仓库根目录执行）：

```bash
docker compose --profile build run --rm frontend-build   # → frontend/dist
```

`frontend/nginx.conf` 已包含：SPA 回退、`/assets/` 长缓存、`/api/` 反代到 `backend:8080`、
SSE 关闭缓冲、`client_max_body_size 60m`。改完前端只需重新 `pnpm build`，无需重启容器。

## 测试

### 单元 / 组件测试（Vitest + @vue/test-utils + jsdom）

```bash
pnpm test:unit         # 跑一次
pnpm test:unit:watch   # watch 模式
```

| 测试文件 | 覆盖内容 |
| -------- | -------- |
| `src/api/http.spec.ts` | fetch 封装：JSON 解析、请求头与 body、后端 message 透传、非 JSON 错误回退、纯文本与 FormData、DELETE、SSE 分帧解析 |
| `src/stores/auth.spec.ts` | localStorage 恢复/损坏兜底、登录成功持久化、失败不改状态、注册即登录、昵称回退、退出清理 |
| `src/stores/chat.spec.ts` | 首问自动建会话、复用已有会话、流式增量拼接与引用片段、中断保留部分回答、失败提示、空白/未登录不发请求、历史回填（新/旧 refs 格式）、空会话兜底、删除会话与重置 |
| `src/stores/documents.spec.ts` | 列表加载与分块汇总、接口失败兜底 |
| `src/views/LoginView.spec.ts` | 空表单校验、登录成功跳转、错误提示、注册模式校验与带昵称注册 |
| `src/components/AppSidebar.spec.ts` | 用户/知识库统计展示、会话列表渲染、点击会话跳转、删除确认（确认/取消）、退出登录 |
| `src/components/MarkdownMessage.spec.ts` | 粗体/列表/代码块/表格渲染、外链新窗口、HTML 与脚本过滤 |

接口层统一用 `vi.mock('@/api/...')` 打桩，测试不依赖后端与网络。

### 端到端测试（Playwright）

```bash
npx playwright install   # 首次需安装浏览器
pnpm test:e2e            # 会自动拉起 dev server（见 playwright.config.ts）
```

`e2e/vue.spec.ts` 覆盖纯前端路径：未登录跳转 `/login`、登录/注册切换、空表单校验提示，不依赖后端接口。

## 其他脚本

```bash
pnpm type-check   # vue-tsc 类型检查（含 src 下的 .spec.ts）
pnpm lint         # oxlint + eslint
pnpm format       # oxfmt 格式化 src/
```

## 登录态与数据流

- **登录**：`stores/auth.ts` 调 `POST /api/users/login`，成功后把令牌存入 `localStorage.rag.token`、
  用户信息存入 `localStorage.rag.user`；`api/http.ts` 为所有请求自动注入 `Authorization: Bearer <token>`。
  令牌失效时后端返回 401，前端会清除本地令牌并在下次进入页面时回到登录页。
- **会话**：`stores/chat.ts` 在首条提问时调 `POST /api/sessions` 建会话，随后
  `POST /api/rag/chat/stream`（SSE）带上 `sessionId`，用户身份由令牌决定；后端在生成结束后把提问与完整回答写入 `chat_message`。
- **历史**：点击侧边栏会话 → `GET /api/sessions/{id}/messages` 回填消息并展示可展开的「参考 N 个知识片段」；
  删除会话 → `DELETE /api/sessions/{id}`（后端外键级联删除消息记录）。后端会校验会话归属，访问他人会话返回 400。
- **路由守卫**：`router.beforeEach` 拦截未登录访问 `/chat`、`/admin`；`/admin` 还要求 `auth.isAdmin`，
  否则回落到 `/chat`（后端 `AdminInterceptor` 同样会校验，前端守卫只是体验层）。已登录访问 `/login` 会跳到 `/chat`（管理员跳到 `/admin`）。

> 会话与消息按登录用户归属，切换浏览器或清除 `localStorage` 后需要重新登录。

## 相关文档

- [../docs/ARCHITECTURE.md](../docs/ARCHITECTURE.md)：整体架构与流式问答时序
- [../docs/DEPLOYMENT.md](../docs/DEPLOYMENT.md)：部署与反向代理
- [../CONTRIBUTING.md](../CONTRIBUTING.md)：命令、约定与提交规范
