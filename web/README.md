# 企业智能知识库 · 前端

RAG 知识库问答系统的前端工程，后端为同仓库根目录下的 Spring Boot 服务（只提供 `/api/**` 接口）。

- **智能问答**：输入问题 → 后端检索 Milvus + 大模型生成 → 展示答案
- **文档管理**：拖拽/点击上传 PDF，展示入库文档列表，支持单篇删除与一键清空

## 技术栈

| 类别 | 技术 |
| ---- | ---- |
| 框架 | Vue 3（`<script setup>` + TypeScript） |
| 构建 | Vite 8 |
| 路由 | Vue Router（`/chat`、`/docs`） |
| 状态 | Pinia（`chat`、`documents` 两个 store） |
| 样式 | Tailwind CSS v4，通过 `@tailwindcss/vite` 插件接入 |
| 图标 | Lucide（CDN UMD + 自定义 `v-icon` 指令，无需 npm 依赖） |
| 包管理 | pnpm |
| 测试 | Playwright（`e2e/`） |

## 快速开始

```bash
pnpm install
pnpm dev          # http://localhost:5173
```

开发前请先启动后端（仓库根目录）：

```bash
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
web/
├── index.html                  # HTML 模板：标题、Lucide CDN、body 基础类
├── vite.config.ts              # 插件（含 @tailwindcss/vite）与 /api 代理
└── src/
    ├── main.ts                 # 挂载应用 + 注册 v-icon 指令
    ├── App.vue                 # 布局外壳：侧边栏 + 顶栏 + RouterView
    ├── assets/main.css         # Tailwind 入口 + @theme 主题变量
    ├── router/index.ts         # / → /chat，/docs
    ├── api/
    │   ├── http.ts             # fetch 封装（JSON / 表单 / 纯文本 / DELETE，统一错误提示）
    │   └── rag.ts              # 文档与问答接口定义
    ├── stores/
    │   ├── chat.ts             # 消息列表、发送、新对话
    │   └── documents.ts        # 文档列表、分块总数、加载状态
    ├── components/
    │   ├── AppSidebar.vue      # 桌面端侧边栏（导航、知识库信息、新对话）
    │   └── AppHeader.vue       # 顶栏（移动端 Tab、桌面端标题）
    └── views/
        ├── ChatView.vue        # 问答页
        └── DocsView.vue        # 文档管理页
```

## 样式约定（Tailwind v4）

项目**没有 `tailwind.config.js`**，主题全部写在 `src/assets/main.css` 的 `@theme` 中：

```css
@import 'tailwindcss';

@theme {
  --color-primary-500: #407b43;                    /* primary 50~900 完整色板 */
  --font-sans: 'PingFang SC', 'Microsoft YaHei', ...;
  --animate-fade-up: fade-up 0.28s ease-out both;  /* → animate-fade-up */
  @keyframes fade-up { ... }
}
```

新增设计变量（颜色、字体、动画）都加到 `@theme` 里，Tailwind 会自动生成对应工具类。
`primary` 主色用 `bg-primary-500` / `text-primary-700` 这类类名，动画用 `animate-fade-up`。

### 图标

`index.html` 引入 Lucide UMD，`main.ts` 注册全局指令：

```vue
<span v-icon="'bot'" class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full"></span>
```

## 构建与部署

```bash
pnpm build        # 类型检查 + 打包，产物在 dist/
pnpm preview      # 本地预览构建产物
```

Nginx 部署示例（静态资源 + API 反代）：

```nginx
server {
    listen 80;
    root /usr/share/nginx/html;          # 指向 web/dist

    location / {
        try_files $uri $uri/ /index.html;   # history 路由回退
    }

    location /api/ {
        proxy_pass http://127.0.0.1:8080;
        proxy_set_header Host $host;
        proxy_set_header X-Real-IP $remote_addr;
        proxy_read_timeout 300s;            # 问答/入库耗时较长
    }
}
```

## 其他脚本

```bash
pnpm type-check   # vue-tsc 类型检查
pnpm lint         # oxlint + eslint
pnpm format       # oxfmt 格式化 src/
pnpm test:e2e     # Playwright 端到端测试（首次需 npx playwright install）
```

## 当前状态

- 问答接口暂未携带 `sessionId` / `userId`，对话记录（`chat_message`）不会落库；
  后端已提供 `/api/users`、`/api/sessions` 相关接口，接入时在 `api/` 新增模块，
  并在 `stores/chat.ts` 的 `send()` 里带上会话 ID 即可。
