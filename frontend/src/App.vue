<script setup lang="ts">
import { computed, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import AppHeader from '@/components/AppHeader.vue'
import AppSidebar from '@/components/AppSidebar.vue'
import { useAuthStore } from '@/stores/auth'
import { useChatStore } from '@/stores/chat'
import { useDocumentsStore } from '@/stores/documents'
import { useUiStore } from '@/stores/ui'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const chat = useChatStore()
const documents = useDocumentsStore()
const ui = useUiStore()

const isPublic = computed(() => route.meta.public === true)

/** 首次进入受保护页面时用令牌换一次用户信息，令牌失效则回到登录页 */
let validated = false

// 进入受保护页面时刷新文档列表与会话列表（登录后跳转也会触发）
watch(
  () => route.path,
  async () => {
    ui.closeSidebar()
    if (isPublic.value) return

    if (!validated) {
      validated = true
      const profile = await auth.refresh()
      if (!profile) {
        await router.replace({ path: '/login', query: { redirect: route.fullPath } })
        return
      }
    }
    await Promise.all([documents.load(), chat.loadSessions()])
  },
  { immediate: true },
)
</script>

<template>
  <!-- 登录 / 注册：整屏居中，不显示侧边栏和顶栏 -->
  <RouterView v-if="isPublic" />

  <div v-else class="flex h-dvh w-full overflow-hidden">
    <AppSidebar />

    <!-- 移动端抽屉遮罩 -->
    <div
      v-if="ui.sidebarOpen"
      class="fixed inset-0 z-30 bg-slate-900/40 backdrop-blur-sm md:hidden"
      @click="ui.closeSidebar()"
    ></div>

    <div class="relative flex min-w-0 flex-1 flex-col overflow-hidden bg-slate-50">
      <div
        class="pointer-events-none absolute -left-24 top-8 h-80 w-80 rounded-full bg-primary-400/20 blur-3xl"
      ></div>
      <div
        class="pointer-events-none absolute -right-28 bottom-0 h-96 w-96 rounded-full bg-primary-600/10 blur-3xl"
      ></div>

      <AppHeader />

      <RouterView />
    </div>
  </div>
</template>
