/// <reference types="vite/client" />

// 让普通 tsc / IDE 语言服务也能识别 .vue 导入；构建期 vue-tsc 会用真实 SFC 类型覆盖它。
declare module '*.vue' {
  import type { DefineComponent } from 'vue'

  const component: DefineComponent<object, object, unknown>
  export default component
}
