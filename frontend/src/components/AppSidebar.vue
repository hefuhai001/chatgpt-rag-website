<script setup lang="ts">
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'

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

/**
 * 用户端只有「智能问答」；管理员额外看到「后台管理」入口。
 * 文档上传 / 删除属于后台操作，不再出现在用户端菜单里。
 */
const tabs = computed(() => {
  const items = [{ key: 'chat', to: '/chat', icon: 'message-square', label: '智能问答' }]
  if (auth.isAdmin) {
    items.push({ key: 'admin', to: '/admin', icon: 'settings', label: '后台管理' })
  }
  return items
})

const initial = computed(() => (auth.displayName || '?').slice(0, 1).toUpperCase())

async function newChat() {
  chat.newChat()
  ui.closeSidebar()
  await router.push('/chat')
}

async function openSession(id: string) {
  await chat.openSession(id)
  ui.closeSidebar()
  await router.push('/chat')
}

async function removeSession(event: Event, id: string) {
  event.stopPropagation()
  if (!confirm('确定删除该会话？对应的对话记录会一并删除。')) return
  await chat.removeSession(id)
}

async function logout() {
  auth.signOut()
  chat.newChat()
  ui.closeSidebar()
  await router.replace('/login')
}
</script>

<template>
  <aside
    class="w-72 shrink-0 flex-col bg-slate-900"
    :class="ui.sidebarOpen ? 'fixed inset-y-0 left-0 z-40 flex md:static' : 'hidden md:flex'"
  >
    <div class="flex items-center gap-3 px-5 py-5">
      <div
        class="flex h-10 w-10 shrink-0 items-center justify-center rounded-2xl bg-gradient-to-br from-primary-400 to-primary-600 text-white shadow-lg shadow-primary-500/30"
      >
        <span v-icon="'bot'" class="inline-flex h-5 w-5 [&>svg]:h-full [&>svg]:w-full"></span>
      </div>
      <div class="min-w-0 flex-1">
        <p class="truncate text-sm font-semibold text-white">企业智能知识库</p>
        <p class="truncate text-xs text-slate-400">RAG 知识库</p>
      </div>
      <button
        type="button"
        class="flex h-8 w-8 items-center justify-center rounded-lg text-slate-400 hover:bg-white/10 md:hidden"
        aria-label="关闭菜单"
        @click="ui.closeSidebar()"
      >
        <span v-icon="'x'" class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full"></span>
      </button>
    </div>

    <div class="px-4">
      <button
        type="button"
        class="flex w-full items-center justify-center gap-2 rounded-xl bg-gradient-to-r from-primary-500 to-primary-600 px-4 py-2.5 text-sm font-semibold text-white shadow-lg shadow-primary-500/30 transition hover:brightness-110 active:scale-[.98]"
        @click="newChat"
      >
        <span v-icon="'plus'" class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full"></span>
        新对话
      </button>
    </div>

    <nav class="mt-5 px-4">
      <ul class="space-y-1">
        <li v-for="t in tabs" :key="t.key">
          <RouterLink
            :to="t.to"
            class="group flex w-full items-center gap-3 rounded-xl px-3 py-2 text-left text-sm transition"
            :class="
              route.path === t.to
                ? 'bg-white/10 text-white'
                : 'text-slate-300 hover:bg-white/5 hover:text-white'
            "
            @click="ui.closeSidebar()"
          >
            <span
              class="flex h-7 w-7 shrink-0 items-center justify-center rounded-lg transition"
              :class="
                route.path === t.to
                  ? 'bg-primary-500 text-white'
                  : 'bg-slate-800 text-primary-300 group-hover:bg-primary-500 group-hover:text-white'
              "
            >
              <span v-icon="t.icon" class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full"></span>
            </span>
            <span class="min-w-0 truncate">{{ t.label }}</span>
            <span
              v-if="route.path === t.to"
              class="ml-auto h-1.5 w-1.5 shrink-0 rounded-full bg-primary-400"
            ></span>
          </RouterLink>
        </li>
      </ul>
    </nav>

    <!-- 会话历史 -->
    <div class="mt-6 flex min-h-0 flex-1 flex-col px-4 pb-2">
      <div class="flex items-center justify-between px-2">
        <p class="text-[11px] font-semibold uppercase tracking-widest text-slate-500">会话历史</p>
        <span class="text-[11px] text-slate-600">{{ chat.sessions.length }}</span>
      </div>

      <div v-if="chat.loadingSessions" class="mt-3 flex items-center gap-2 px-2 text-xs text-slate-500">
        <span v-icon="'loader-circle'" class="inline-flex h-3.5 w-3.5 animate-spin [&>svg]:h-full [&>svg]:w-full"></span>
        加载中…
      </div>

      <p v-else-if="!chat.sessions.length" class="mt-3 px-2 text-xs leading-relaxed text-slate-500">
        还没有会话，提问后会自动保存对话记录
      </p>

      <ul v-else class="mt-2 min-h-0 flex-1 space-y-1 overflow-y-auto pb-1">
        <li v-for="s in chat.sessions" :key="s.id">
          <button
            type="button"
            class="group flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-xs transition"
            :class="
              chat.sessionId === s.id
                ? 'bg-white/10 text-white'
                : 'text-slate-300 hover:bg-white/5 hover:text-white'
            "
            @click="openSession(s.id)"
          >
            <span v-icon="'message-circle'" class="inline-flex h-3.5 w-3.5 shrink-0 text-slate-500 [&>svg]:h-full [&>svg]:w-full"></span>
            <span class="min-w-0 flex-1 truncate">{{ s.title }}</span>
            <span class="shrink-0 text-[10px] text-slate-500">{{ s.messageCount }}</span>
            <span
              class="shrink-0 text-slate-500 opacity-0 transition hover:text-rose-400 group-hover:opacity-100"
              title="删除会话"
              @click="removeSession($event, s.id)"
            >
              <span v-icon="'trash-2'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
            </span>
          </button>
        </li>
      </ul>
    </div>

    <!-- 知识库统计 + 用户 -->
    <div class="mt-2 border-t border-white/5 px-5 py-4">
      <div class="flex items-center justify-between text-xs">
        <span class="flex items-center gap-1.5 text-slate-400">
          <span v-icon="'files'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
          知识库
        </span>
        <span class="truncate text-slate-200">
          {{ documents.documents.length }} 篇 / {{ documents.totalChunks }} 分块
        </span>
      </div>

      <div class="mt-4 flex items-center gap-2.5">
        <span
          class="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-primary-500 text-xs font-semibold text-white"
        >
          {{ initial }}
        </span>
        <div class="min-w-0 flex-1">
          <p class="truncate text-xs font-medium text-slate-100">{{ auth.displayName }}</p>
          <p class="truncate text-[11px] text-slate-500">@{{ auth.user?.username }}</p>
        </div>
        <button
          type="button"
          class="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg text-slate-400 transition hover:bg-white/10 hover:text-white"
          title="退出登录"
          @click="logout"
        >
          <span v-icon="'log-out'" class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full"></span>
        </button>
      </div>
    </div>
  </aside>
</template>
