<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const ui = useUiStore()

const title = computed(() => String(route.meta.title ?? ''))
const desc = computed(() => String(route.meta.desc ?? ''))
const initial = computed(() => (auth.displayName || '?').slice(0, 1).toUpperCase())

async function logout() {
  auth.signOut()
  await router.replace('/login')
}
</script>

<template>
  <header
    class="relative z-10 flex h-16 shrink-0 items-center justify-between gap-3 border-b border-slate-200/80 bg-white/70 px-4 backdrop-blur-xl sm:px-6 lg:px-10"
  >
    <div class="flex min-w-0 items-center gap-2">
      <!-- 移动端：打开侧边栏抽屉 -->
      <button
        type="button"
        class="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg text-slate-500 transition hover:bg-slate-100 md:hidden"
        aria-label="打开菜单"
        @click="ui.openSidebar()"
      >
        <span v-icon="'menu'" class="inline-flex h-5 w-5 [&>svg]:h-full [&>svg]:w-full"></span>
      </button>

      <div class="min-w-0">
        <h1 class="truncate text-base font-semibold tracking-tight text-slate-800">{{ title }}</h1>
        <p class="hidden truncate text-xs text-slate-400 sm:block">{{ desc }}</p>
      </div>
    </div>

    <div class="flex shrink-0 items-center gap-2">
      <span
        class="hidden items-center gap-2 rounded-full border border-primary-200 bg-primary-50 px-3 py-1.5 text-xs font-medium text-primary-700 sm:inline-flex"
      >
        <span v-icon="'cpu'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
        deepseek-chat
      </span>

      <!-- 桌面端用户信息在侧边栏，这里只给移动端留一个退出入口 -->
      <button
        type="button"
        class="flex items-center gap-2 rounded-full border border-slate-200 bg-white px-2 py-1.5 text-xs text-slate-600 transition hover:border-primary-300 md:hidden"
        @click="logout"
      >
        <span
          class="flex h-6 w-6 items-center justify-center rounded-full bg-primary-500 text-[11px] font-semibold text-white"
        >
          {{ initial }}
        </span>
        <span class="max-w-[6rem] truncate">{{ auth.displayName }}</span>
      </button>
    </div>
  </header>
</template>
