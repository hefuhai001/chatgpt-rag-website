import { ref } from 'vue'
import { defineStore } from 'pinia'

import { chat as chatApi } from '@/api/rag'

const WELCOME_TEXT =
  '您好！我是企业智能助手，基于公司知识库为您解答问题。\n您可以问我关于产品、服务、制度等任何问题 😊'

export interface ChatItem {
  id: number
  role: 'user' | 'bot'
  text?: string
  loading?: boolean
}

/**
 * 会话消息（侧边栏"新对话"与问答页共用）
 */
export const useChatStore = defineStore('chat', () => {
  const messages = ref<ChatItem[]>([{ id: 1, role: 'bot', text: WELCOME_TEXT }])
  const sending = ref(false)
  let seq = 1

  function reset() {
    messages.value = [{ id: ++seq, role: 'bot', text: WELCOME_TEXT }]
  }

  function replace(id: number, text: string) {
    const index = messages.value.findIndex((item) => item.id === id)
    if (index > -1) messages.value[index] = { id, role: 'bot', text }
  }

  async function send(question: string) {
    const text = question.trim()
    if (!text || sending.value) return

    messages.value.push({ id: ++seq, role: 'user', text })
    const loadingId = ++seq
    messages.value.push({ id: loadingId, role: 'bot', loading: true })
    sending.value = true

    try {
      replace(loadingId, await chatApi(text))
    } catch (e) {
      replace(loadingId, e instanceof Error ? e.message : '抱歉，服务暂时不可用，请稍后重试')
    } finally {
      sending.value = false
    }
  }

  return { messages, sending, send, reset }
})
