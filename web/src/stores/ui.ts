import { ref } from 'vue'
import { defineStore } from 'pinia'

/**
 * 移动端侧边栏抽屉开关
 */
export const useUiStore = defineStore('ui', () => {
  const sidebarOpen = ref(false)

  function openSidebar() {
    sidebarOpen.value = true
  }

  function closeSidebar() {
    sidebarOpen.value = false
  }

  return { sidebarOpen, openSidebar, closeSidebar }
})
