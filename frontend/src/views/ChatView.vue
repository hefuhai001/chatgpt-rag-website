<script setup lang="ts">
import { nextTick, onMounted, ref, watch } from 'vue'

import MarkdownMessage from '@/components/MarkdownMessage.vue'
import { useChatStore } from '@/stores/chat'

const chat = useChatStore()

const input = ref('')
const listEl = ref<HTMLElement | null>(null)
const inputEl = ref<HTMLInputElement | null>(null)

const quicks = [
  { icon: 'shield-check', label: '产品保修期', text: '产品保修期是多久？' },
  { icon: 'rotate-ccw', label: '退款流程', text: '如何申请退款？' },
  { icon: 'clock', label: '客服时间', text: '客服工作时间？' },
  { icon: 'phone', label: '联系方式', text: '联系我们的方式' },
]

async function scrollToBottom() {
  await nextTick()
  if (listEl.value) listEl.value.scrollTop = listEl.value.scrollHeight
}

async function send(text?: string) {
  const question = (text ?? input.value).trim()
  if (!question || chat.sending) return

  input.value = ''
  await chat.send(question)
  inputEl.value?.focus()
  await scrollToBottom()
}

watch(
  // revision 会随每个流式片段自增，保证输出过程中始终跟随到底部
  () => [chat.messages.length, chat.sessionId, chat.revision],
  () => scrollToBottom(),
)

onMounted(scrollToBottom)
</script>

<template>
  <main
    ref="listEl"
    class="relative z-10 flex-1 space-y-6 overflow-x-hidden overflow-y-auto px-6 py-8 lg:px-10"
  >
    <div
      v-for="m in chat.messages"
      :key="m.id"
      class="mx-auto flex w-full max-w-4xl animate-fade-up gap-3"
      :class="m.role === 'user' ? 'flex-row-reverse' : ''"
    >
      <div
        class="flex h-10 w-10 shrink-0 items-center justify-center rounded-full shadow-sm"
        :class="
          m.role === 'user'
            ? 'bg-amber-400 text-white'
            : 'bg-gradient-to-br from-primary-500 to-primary-700 text-white'
        "
      >
        <span
          v-icon="m.role === 'user' ? 'user' : 'bot'"
          class="inline-flex h-5 w-5 [&>svg]:h-full [&>svg]:w-full"
        ></span>
      </div>

      <div
        v-if="m.loading"
        class="flex items-center gap-1.5 rounded-2xl rounded-tl-md bg-white px-5 py-4 ring-1 ring-slate-200"
      >
        <span class="h-2 w-2 animate-bounce rounded-full bg-primary-400"></span>
        <span class="h-2 w-2 animate-bounce rounded-full bg-primary-400 [animation-delay:-0.15s]"></span>
        <span class="h-2 w-2 animate-bounce rounded-full bg-primary-400 [animation-delay:-0.3s]"></span>
      </div>

      <div
        v-else
        class="min-w-0 max-w-[78%] break-words rounded-2xl px-5 py-3.5 text-[15px] leading-relaxed"
        :class="
          m.role === 'user'
            ? 'rounded-tr-md bg-primary-500 text-white shadow-md shadow-primary-500/25'
            : 'rounded-tl-md bg-white text-slate-700 ring-1 ring-slate-200'
        "
      >
        <MarkdownMessage :text="m.text" :tone="m.role" :streaming="m.streaming" />
        <span
          v-if="m.role === 'bot' && m.refsCount"
          class="mt-1.5 flex items-center gap-1 text-[11px] text-slate-400"
        >
          <span v-icon="'book-open'" class="inline-flex h-3 w-3 [&>svg]:h-full [&>svg]:w-full"></span>
          引用 {{ m.refsCount }} 段文档内容
        </span>
      </div>
    </div>
  </main>

  <div class="relative z-10 shrink-0 border-t border-slate-200/80 bg-white/70 px-6 py-5 backdrop-blur-xl lg:px-10">
    <div class="mx-auto w-full max-w-4xl">
      <div class="mb-3 flex flex-wrap items-center gap-x-4 gap-y-1.5">
        <span class="text-[11px] text-slate-300">试试问</span>
        <button
          v-for="q in quicks"
          :key="q.text"
          type="button"
          @click="send(q.text)"
          class="flex items-center gap-1 text-xs text-slate-400 transition hover:text-primary-600"
        >
          <span v-icon="q.icon" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
          {{ q.label }}
        </button>
      </div>

      <div class="flex items-center gap-3">
        <input
          ref="inputEl"
          v-model="input"
          @keydown.enter="send()"
          :disabled="chat.sending"
          type="text"
          autocomplete="off"
          placeholder="请输入您的问题..."
          class="min-w-0 flex-1 rounded-2xl border border-slate-200 bg-slate-50 px-5 py-4 text-[15px] text-slate-700 outline-none transition placeholder:text-slate-400 focus:border-primary-400 focus:bg-white focus:ring-4 focus:ring-primary-500/15 disabled:opacity-60"
        />
        <button
          type="button"
          @click="send()"
          :disabled="chat.sending"
          class="flex shrink-0 items-center gap-2 rounded-2xl bg-gradient-to-r from-primary-500 to-primary-600 px-6 py-4 text-sm font-semibold text-white shadow-lg shadow-primary-500/30 transition hover:brightness-110 active:scale-95 disabled:cursor-not-allowed disabled:opacity-50"
        >
          <span class="hidden sm:inline">发送</span>
          <span v-icon="'send'" class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full"></span>
        </button>
      </div>

      <p class="mt-2.5 flex items-center justify-center gap-1.5 text-[11px] text-slate-400">
        <span v-icon="'info'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
        回答基于已导入的文档内容生成，重要信息请人工核实
      </p>
    </div>
  </div>
</template>
