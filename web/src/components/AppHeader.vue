<script setup lang="ts">
import { computed } from 'vue'
import { useRoute } from 'vue-router'

const route = useRoute()

const tabs = [
  { key: 'chat', to: '/chat', icon: 'message-square', label: '智能问答' },
  { key: 'docs', to: '/docs', icon: 'folder-open', label: '文档管理' },
]

const title = computed(() => String(route.meta.title ?? ''))
const desc = computed(() => String(route.meta.desc ?? ''))
</script>

<template>
  <header
    class="relative z-10 flex h-16 shrink-0 items-center justify-between gap-4 border-b border-slate-200/80 bg-white/70 px-4 backdrop-blur-xl sm:px-6 lg:px-10"
  >
    <!-- 移动端：视图切换（桌面端在侧边栏） -->
    <nav class="flex min-w-0 items-center gap-1 rounded-xl bg-slate-100 p-1 md:hidden">
      <RouterLink
        v-for="t in tabs"
        :key="t.key"
        :to="t.to"
        class="flex items-center gap-2 rounded-lg px-3 py-2 text-xs font-medium transition"
        :class="
          route.path === t.to ? 'bg-white text-primary-700 shadow-sm' : 'text-slate-500'
        "
      >
        <span v-icon="t.icon" class="inline-flex h-4 w-4 shrink-0 [&>svg]:h-full [&>svg]:w-full"></span>
        <span class="hidden sm:inline">{{ t.label }}</span>
      </RouterLink>
    </nav>

    <!-- 桌面端：当前视图标题 -->
    <div class="hidden min-w-0 md:block">
      <h1 class="truncate text-base font-semibold tracking-tight text-slate-800">{{ title }}</h1>
      <p class="truncate text-xs text-slate-400">{{ desc }}</p>
    </div>

    <span
      class="inline-flex shrink-0 items-center gap-2 rounded-full border border-primary-200 bg-primary-50 px-3 py-1.5 text-xs font-medium text-primary-700"
    >
      <span v-icon="'cpu'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
      deepseek-chat
    </span>
  </header>
</template>
