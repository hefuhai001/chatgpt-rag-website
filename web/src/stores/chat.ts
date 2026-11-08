import { ref } from 'vue'
import { defineStore } from 'pinia'

import { chat as chatApi } from '@/api/rag'
import {
  createSession,
  deleteSession,
  listMessages,
  listSessions,
  type ChatSession,
} from '@/api/sessions'
import { useAuthStore } from '@/stores/auth'

const WELCOME_TEXT =
  '您好！我是企业智能助手，基于公司知识库为您解答问题。\n您可以问我关于产品、服务、制度等任何问题 😊'

export interface ChatItem {
  id: number
  role: 'user' | 'bot'
  text?: string
  loading?: boolean
  /** 回答引用的知识库片段数量（历史消息才有） */
  refsCount?: number
}

function parseRefsCount(refs: string | null): number | undefined {
  if (!refs) return undefined
  try {
    const parsed: unknown = JSON.parse(refs)
    return Array.isArray(parsed) && parsed.length > 0 ? parsed.length : undefined
  } catch {
    return undefined
  }
}

/**
 * 会话消息 + 会话列表（侧边栏与问答页共用）
 */
export const useChatStore = defineStore('chat', () => {
  let seq = 1

  function welcome(): ChatItem {
    return { id: ++seq, role: 'bot', text: WELCOME_TEXT }
  }

  const messages = ref<ChatItem[]>([welcome()])
  const sending = ref(false)
  const sessionId = ref<string | null>(null)
  const sessions = ref<ChatSession[]>([])
  const loadingSessions = ref(false)

  function reset() {
    messages.value = [welcome()]
    sessionId.value = null
  }

  function replace(id: number, text: string) {
    const index = messages.value.findIndex((item) => item.id === id)
    if (index > -1) messages.value[index] = { id, role: 'bot', text }
  }

  /** 拉取当前用户的会话列表 */
  async function loadSessions() {
    const auth = useAuthStore()
    if (!auth.user) {
      sessions.value = []
      return
    }
    loadingSessions.value = true
    try {
      sessions.value = await listSessions(auth.user.id)
    } catch {
      sessions.value = []
    } finally {
      loadingSessions.value = false
    }
  }

  /** 打开某个历史会话，加载其消息记录 */
  async function openSession(id: string) {
    if (sending.value) return
    sessionId.value = id
    try {
      const history = await listMessages(id)
      messages.value = history.map<ChatItem>((m) => ({
        id: ++seq,
        role: m.role === 'user' ? 'user' : 'bot',
        text: m.content,
        refsCount: m.role === 'user' ? undefined : parseRefsCount(m.refs),
      }))
      if (!messages.value.length) messages.value = [welcome()]
    } catch {
      messages.value = [welcome()]
    }
  }

  /** 新对话：清空消息，等首次提问时再创建会话 */
  function newChat() {
    reset()
  }

  async function send(question: string) {
    const text = question.trim()
    const auth = useAuthStore()
    if (!text || sending.value || !auth.user) return

    messages.value.push({ id: ++seq, role: 'user', text })
    const loadingId = ++seq
    messages.value.push({ id: loadingId, role: 'bot', loading: true })
    sending.value = true

    try {
      // 首条提问时创建会话，标题取问题前 30 字
      if (!sessionId.value) {
        const created = await createSession(auth.user.id, text.slice(0, 30))
        sessionId.value = created.id
      }
      replace(loadingId, await chatApi(text, sessionId.value, auth.user.id))
      await loadSessions()
    } catch (e) {
      replace(loadingId, e instanceof Error ? e.message : '抱歉，服务暂时不可用，请稍后重试')
    } finally {
      sending.value = false
    }
  }

  /** 删除会话；若删除的是当前会话则回到新对话 */
  async function removeSession(id: string) {
    await deleteSession(id)
    if (sessionId.value === id) reset()
    await loadSessions()
  }

  return {
    messages,
    sending,
    sessionId,
    sessions,
    loadingSessions,
    send,
    reset,
    newChat,
    loadSessions,
    openSession,
    removeSession,
  }
})
