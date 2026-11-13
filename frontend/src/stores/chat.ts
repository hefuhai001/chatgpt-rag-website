import { ref } from 'vue'
import { defineStore } from 'pinia'

import { streamChat, type RagRef } from '@/api/rag'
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
  /** 等待首个增量片段时展示的加载动画 */
  loading?: boolean
  /** 正在流式输出（展示光标） */
  streaming?: boolean
  /** 回答引用的知识库片段（含来源与相似度） */
  refs?: RagRef[]
}

function toRef(item: unknown): RagRef | null {
  // 旧版本只存了字符串数组（["片段"]），这里做兼容
  if (typeof item === 'string') {
    return item ? { source: '', score: 0, text: item } : null
  }
  if (item && typeof item === 'object') {
    const raw = item as Record<string, unknown>
    const text = typeof raw.text === 'string' ? raw.text : ''
    if (!text) return null
    return {
      source: typeof raw.source === 'string' ? raw.source : '',
      score: typeof raw.score === 'number' ? raw.score : 0,
      text,
    }
  }
  return null
}

/** 解析历史消息里存的 refs JSON（新格式为对象数组，旧格式为字符串数组） */
function parseRefs(refs: string | null): RagRef[] | undefined {
  if (!refs) return undefined
  try {
    const parsed: unknown = JSON.parse(refs)
    if (!Array.isArray(parsed)) return undefined
    const list = parsed.map(toRef).filter((ref): ref is RagRef => ref !== null)
    return list.length > 0 ? list : undefined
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
  /** 每收到一个增量片段自增，供视图滚动到底部 */
  const revision = ref(0)
  /** 参与检索的知识库；空数组表示使用后端默认知识库 */
  const selectedKbIds = ref<string[]>([])

  function reset() {
    messages.value = [welcome()]
    sessionId.value = null
  }

  function patch(id: number, changes: Partial<ChatItem>) {
    const index = messages.value.findIndex((item) => item.id === id)
    const current = messages.value[index]
    if (!current) return
    messages.value[index] = { ...current, ...changes }
    revision.value++
  }

  /** 追加流式文本，首个片段到达后去掉加载动画 */
  function appendDelta(id: number, delta: string) {
    const index = messages.value.findIndex((item) => item.id === id)
    const current = messages.value[index]
    if (!current) return
    messages.value[index] = { ...current, text: (current.text ?? '') + delta, loading: false }
    revision.value++
  }

  /** 拉取当前登录用户的会话列表 */
  async function loadSessions() {
    const auth = useAuthStore()
    if (!auth.user) {
      sessions.value = []
      return
    }
    loadingSessions.value = true
    try {
      sessions.value = await listSessions()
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
        refs: m.role === 'user' ? undefined : parseRefs(m.refs),
      }))
      if (!messages.value.length) messages.value = [welcome()]
    } catch {
      messages.value = [welcome()]
    }
  }

  /** 新对话：清空消息，等首次提问时再创建会话 */
  function newChat() {
    if (sending.value) return
    reset()
  }

  /** 当前进行中的流式请求，供"停止生成"中断 */
  let controller: AbortController | null = null

  /** 用户主动停止生成：中断请求，已输出的内容保留 */
  function stop() {
    controller?.abort()
  }

  async function send(question: string) {
    const text = question.trim()
    const auth = useAuthStore()
    if (!text || sending.value || !auth.user) return

    messages.value.push({ id: ++seq, role: 'user', text })
    const botId = ++seq
    messages.value.push({ id: botId, role: 'bot', text: '', loading: true, streaming: true })
    sending.value = true

    const currentController = new AbortController()
    controller = currentController

    try {
      // 首条提问时创建会话，标题取问题前 30 字
      if (!sessionId.value) {
        const created = await createSession(text.slice(0, 30))
        sessionId.value = created.id
      }

      await streamChat(
        text,
        {
          onDelta: (delta) => appendDelta(botId, delta),
          onDone: ({ refs }) => patch(botId, { refs: refs.length > 0 ? refs : undefined }),
        },
        {
          sessionId: sessionId.value,
          kbIds: selectedKbIds.value.length > 0 ? [...selectedKbIds.value] : undefined,
          signal: currentController.signal,
        },
      )

      await loadSessions()
    } catch (e) {
      // fetch 中断抛的是 DOMException（不继承 Error），只能看 name
      if (typeof e === 'object' && e !== null && (e as { name?: string }).name === 'AbortError') {
        // 用户点了停止：保留已生成内容，只补一句说明
        appendDelta(botId, '\n\n（已停止生成）')
      } else {
        const message = e instanceof Error ? e.message : '抱歉，服务暂时不可用，请稍后重试'
        const current = messages.value.find((item) => item.id === botId)
        if (current?.text) {
          // 已输出部分内容：保留原文，仅提示中断
          appendDelta(botId, `\n\n（回答中断：${message}）`)
        } else {
          patch(botId, { text: message })
        }
      }
    } finally {
      if (controller === currentController) controller = null
      patch(botId, { loading: false, streaming: false })
      sending.value = false
    }
  }

  /** 删除会话；若删除的是当前会话则回到新对话 */
  async function removeSession(id: string) {
    await deleteSession(id)
    if (sessionId.value === id) reset()
    await loadSessions()
  }

  /** 切换某个知识库是否参与检索 */
  function toggleKb(kbId: string) {
    const next = new Set(selectedKbIds.value)
    if (next.has(kbId)) next.delete(kbId)
    else next.add(kbId)
    selectedKbIds.value = [...next]
  }

  return {
    messages,
    sending,
    sessionId,
    sessions,
    loadingSessions,
    revision,
    selectedKbIds,
    toggleKb,
    send,
    stop,
    reset,
    newChat,
    loadSessions,
    openSession,
    removeSession,
  }
})
