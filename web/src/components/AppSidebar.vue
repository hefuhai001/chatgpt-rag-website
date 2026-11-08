<script setup lang="ts">
import { useRoute, useRouter } from 'vue-router'

import { useChatStore } from '@/stores/chat'
import { useDocumentsStore } from '@/stores/documents'

const route = useRoute()
const router = useRouter()
const chat = useChatStore()
const documents = useDocumentsStore()

const tabs = [
  { key: 'chat', to: '/chat', icon: 'message-square', label: '智能问答' },
  { key: 'docs', to: '/docs', icon: 'folder-open', label: '文档管理' },
]

const knowledge = [
  { icon: 'database', label: '向量库', value: 'Milvus' },
  { icon: 'layers', label: '集合', value: 'pdf_rag_collection' },
  { icon: 'ruler', label: '向量维度', value: '1024' },
]

function newChat() {
  chat.reset()
  router.push('/chat')
}
</script>

<template>
  <aside class="hidden w-72 shrink-0 flex-col bg-slate-900 md:flex">
    <div class="flex items-center gap-3 px-6 py-6">
      <div
        class="flex h-11 w-11 shrink-0 items-center justify-center rounded-2xl bg-gradient-to-br from-primary-400 to-primary-600 text-white shadow-lg shadow-primary-500/30"
      >
        <span v-icon="'bot'" class="inline-flex h-6 w-6 [&>svg]:h-full [&>svg]:w-full"></span>
      </div>
      <div class="min-w-0">
        <p class="truncate text-sm font-semibold text-white">企业智能知识库</p>
        <p class="truncate text-xs text-slate-400">Spring AI · RAG</p>
      </div>
    </div>

    <div class="px-4">
      <button
        type="button"
        @click="newChat"
        class="flex w-full items-center justify-center gap-2 rounded-xl bg-gradient-to-r from-primary-500 to-primary-600 px-4 py-3 text-sm font-semibold text-white shadow-lg shadow-primary-500/30 transition hover:brightness-110 active:scale-[.98]"
      >
        <span v-icon="'plus'" class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full"></span>
        新对话
      </button>
    </div>

    <nav class="mt-7 flex-1 overflow-x-hidden overflow-y-auto px-4 pb-4">
      <p class="px-2 text-[11px] font-semibold uppercase tracking-widest text-slate-500">导航</p>
      <ul class="mt-3 space-y-1">
        <li v-for="t in tabs" :key="t.key">
          <RouterLink
            :to="t.to"
            class="group flex w-full items-center gap-3 rounded-xl px-3 py-2.5 text-left text-sm transition"
            :class="
              route.path === t.to
                ? 'bg-white/10 text-white'
                : 'text-slate-300 hover:bg-white/5 hover:text-white'
            "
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

    <div class="border-t border-white/5 px-6 py-5">
      <p class="text-[11px] font-semibold uppercase tracking-widest text-slate-500">知识库</p>
      <dl class="mt-3 space-y-2 text-xs">
        <div v-for="k in knowledge" :key="k.label" class="flex items-center justify-between gap-3">
          <dt class="flex shrink-0 items-center gap-1.5 text-slate-400">
            <span v-icon="k.icon" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
            {{ k.label }}
          </dt>
          <dd class="truncate text-slate-200">{{ k.value }}</dd>
        </div>
        <div class="flex items-center justify-between gap-3">
          <dt class="flex shrink-0 items-center gap-1.5 text-slate-400">
            <span v-icon="'files'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
            文档
          </dt>
          <dd class="truncate text-slate-200">
            {{ documents.documents.length }} 篇 / {{ documents.totalChunks }} 分块
          </dd>
        </div>
      </dl>
      <div class="mt-4 flex items-center gap-2 text-xs text-slate-400">
        <span class="inline-block h-2 w-2 rounded-full bg-emerald-400"></span>
        服务运行中
      </div>
    </div>
  </aside>
</template>
