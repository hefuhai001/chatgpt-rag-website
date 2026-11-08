import { createApp, type Directive } from 'vue'
import { createPinia } from 'pinia'

import App from './App.vue'
import router from './router'
import './assets/main.css'

declare global {
  interface Window {
    lucide?: { createIcons: () => void }
  }
}

/**
 * 线性图标指令：把 data-lucide 占位符交给 Lucide 渲染成 SVG
 * 用法：<span v-icon="'bot'" class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full" />
 */
function drawIcon(el: HTMLElement, name: string) {
  el.innerHTML = `<i data-lucide="${name}"></i>`
  window.lucide?.createIcons()
}

const icon: Directive<HTMLElement, string> = {
  mounted(el, binding) {
    drawIcon(el, binding.value)
  },
  updated(el, binding) {
    if (binding.value !== binding.oldValue) drawIcon(el, binding.value)
  },
}

const app = createApp(App)

app.use(createPinia())
app.use(router)

app.directive('icon', icon)

app.mount('#app')
