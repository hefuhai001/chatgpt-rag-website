import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api/rag', () => ({ streamChat: vi.fn() }))
vi.mock('@/api/sessions', () => ({
  createSession: vi.fn(),
  listSessions: vi.fn(),
  listMessages: vi.fn(),
  deleteSession: vi.fn(),
}))

import { streamChat, type RagRef } from '@/api/rag'
import { createSession, deleteSession, listMessages, listSessions } from '@/api/sessions'
import type { ChatMessage, ChatSession } from '@/api/sessions'
import { useAuthStore } from '../auth'
import { useChatStore } from '../chat'

const SESSION: ChatSession = {
  id: 's-1',
  userId: 'u-1',
  title: '如何退款？',
  messageCount: 2,
  createdAt: '2026-11-08T22:57:55.360+08:00',
  updatedAt: '2026-11-08T22:57:55.360+08:00',
}

function message(partial: Partial<ChatMessage>): ChatMessage {
  return {
    id: 'm-1',
    sessionId: 's-1',
    userId: 'u-1',
    role: 'user',
    content: '',
    refs: null,
    createdAt: '2026-11-08T22:57:55.360+08:00',
    ...partial,
  }
}

const REF: RagRef = { source: '保修政策.pdf', score: 0.87, text: '保修期为一年' }

/** 让 streamChat 依次推送增量片段，并以 done 事件结束 */
function mockStream(chunks: string[], refs: RagRef[] = []) {
  vi.mocked(streamChat).mockImplementation(async (_question, handlers) => {
    for (const chunk of chunks) handlers.onDelta?.(chunk)
    handlers.onDone?.({ refs })
  })
}

describe('stores/chat', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    localStorage.clear()
    vi.mocked(streamChat).mockReset()
    vi.mocked(createSession).mockReset()
    vi.mocked(listSessions).mockReset()
    vi.mocked(listMessages).mockReset()
    vi.mocked(deleteSession).mockReset()

    useAuthStore().user = {
      id: 'u-1',
      username: 'alice',
      nickname: '爱丽丝',
      enabled: true,
      createdAt: '',
      updatedAt: '',
    }
    vi.mocked(listSessions).mockResolvedValue([])
  })

  it('首条提问会自动创建会话并带上会话 ID', async () => {
    vi.mocked(createSession).mockResolvedValue(SESSION)
    mockStream(['这是回答'])
    const chat = useChatStore()

    await chat.send('如何退款？')

    expect(createSession).toHaveBeenCalledWith('如何退款？')
    expect(streamChat).toHaveBeenCalledWith(
      '如何退款？',
      expect.objectContaining({ onDelta: expect.any(Function) }),
      expect.objectContaining({ sessionId: 's-1', signal: expect.any(AbortSignal) }),
    )
    expect(chat.sessionId).toBe('s-1')
    expect(chat.messages.map((m) => m.role)).toEqual(['bot', 'user', 'bot'])
    expect(chat.messages.at(-1)?.text).toBe('这是回答')
    expect(chat.sending).toBe(false)
  })

  it('已有会话时复用，不重复创建', async () => {
    mockStream(['答案'])
    const chat = useChatStore()
    chat.sessionId = 's-1'

    await chat.send('第二个问题')

    expect(createSession).not.toHaveBeenCalled()
    expect(streamChat).toHaveBeenCalledWith(
      '第二个问题',
      expect.any(Object),
      expect.objectContaining({ sessionId: 's-1' }),
    )
  })

  it('流式片段按顺序追加，并在结束时带上引用片段', async () => {
    vi.mocked(createSession).mockResolvedValue(SESSION)
    mockStream(['保修期', '为一年，', '以发票为准。'], [REF])
    const chat = useChatStore()

    await chat.send('保修期多久？')

    const bot = chat.messages.at(-1)
    expect(bot?.text).toBe('保修期为一年，以发票为准。')
    expect(bot?.refs).toEqual([REF])
    expect(bot?.streaming).toBe(false)
    expect(bot?.loading).toBe(false)
  })

  it('回答失败时把错误信息展示在气泡里', async () => {
    vi.mocked(createSession).mockResolvedValue(SESSION)
    vi.mocked(streamChat).mockRejectedValue(new Error('向量化请求失败（模型 text-embedding-v4）'))
    const chat = useChatStore()

    await chat.send('问题')

    expect(chat.messages.at(-1)?.text).toContain('向量化请求失败')
    expect(chat.messages.at(-1)?.loading).toBeFalsy()
    expect(chat.messages.at(-1)?.streaming).toBe(false)
    expect(chat.sending).toBe(false)
  })

  it('流式中途失败时保留已输出的内容', async () => {
    vi.mocked(createSession).mockResolvedValue(SESSION)
    vi.mocked(streamChat).mockImplementation(async (_question, handlers) => {
      handlers.onDelta?.('已生成一半')
      throw new Error('连接中断')
    })
    const chat = useChatStore()

    await chat.send('问题')

    const bot = chat.messages.at(-1)
    expect(bot?.text).toContain('已生成一半')
    expect(bot?.text).toContain('回答中断：连接中断')
    expect(chat.sending).toBe(false)
  })

  it('停止生成会中断当前请求并保留已输出内容', async () => {
    vi.mocked(createSession).mockResolvedValue(SESSION)
    let signal: AbortSignal | undefined
    vi.mocked(streamChat).mockImplementation((_question, _handlers, options) => {
      signal = options?.signal
      return new Promise<void>((_resolve, reject) => {
        options?.signal?.addEventListener('abort', () => {
          reject(new DOMException('aborted', 'AbortError'))
        })
      })
    })

    const chat = useChatStore()
    const pending = chat.send('问题')

    await vi.waitFor(() => expect(signal).toBeDefined())
    chat.stop()
    await pending

    expect(signal?.aborted).toBe(true)
    expect(chat.sending).toBe(false)
    expect(chat.messages.at(-1)?.text).toContain('已停止生成')
    expect(chat.messages.at(-1)?.streaming).toBe(false)
    expect(chat.messages.at(-1)?.loading).toBe(false)
  })

  it('空白问题不发起请求', async () => {
    const chat = useChatStore()

    await chat.send('   ')

    expect(streamChat).not.toHaveBeenCalled()
    expect(chat.messages).toHaveLength(1)
  })

  it('未登录时不发起请求', async () => {
    useAuthStore().user = null
    const chat = useChatStore()

    await chat.send('问题')

    expect(streamChat).not.toHaveBeenCalled()
  })

  it('打开历史会话会回填消息与引用片段', async () => {
    vi.mocked(listMessages).mockResolvedValue([
      message({ id: 'm-1', role: 'user', content: '如何退款？' }),
      message({
        id: 'm-2',
        role: 'assistant',
        content: '在订单页申请。',
        refs: '[{"source":"退款说明.pdf","score":0.72,"text":"片段A"},{"source":"FAQ.pdf","score":0.66,"text":"片段B"}]',
      }),
    ])
    const chat = useChatStore()

    await chat.openSession('s-1')

    expect(chat.sessionId).toBe('s-1')
    expect(chat.messages).toHaveLength(2)
    expect(chat.messages[0]?.role).toBe('user')
    expect(chat.messages[1]?.role).toBe('bot')
    expect(chat.messages[1]?.refs).toEqual([
      { source: '退款说明.pdf', score: 0.72, text: '片段A' },
      { source: 'FAQ.pdf', score: 0.66, text: '片段B' },
    ])
  })

  it('兼容旧版历史数据（refs 为字符串数组）', async () => {
    vi.mocked(listMessages).mockResolvedValue([
      message({ id: 'm-1', role: 'assistant', content: '旧回答', refs: '["片段A","片段B"]' }),
    ])
    const chat = useChatStore()

    await chat.openSession('s-1')

    expect(chat.messages[0]?.refs).toEqual([
      { source: '', score: 0, text: '片段A' },
      { source: '', score: 0, text: '片段B' },
    ])
  })

  it('空会话回退到欢迎语', async () => {
    vi.mocked(listMessages).mockResolvedValue([])
    const chat = useChatStore()

    await chat.openSession('s-1')

    expect(chat.messages).toHaveLength(1)
    expect(chat.messages[0]?.role).toBe('bot')
  })

  it('历史接口异常时展示欢迎语而不是崩溃', async () => {
    vi.mocked(listMessages).mockRejectedValue(new Error('会话不存在'))
    const chat = useChatStore()

    await chat.openSession('missing')

    expect(chat.messages).toHaveLength(1)
  })

  it('删除当前会话会重置视图', async () => {
    vi.mocked(deleteSession).mockResolvedValue()
    const chat = useChatStore()
    chat.sessionId = 's-1'

    await chat.removeSession('s-1')

    expect(deleteSession).toHaveBeenCalledWith('s-1')
    expect(chat.sessionId).toBeNull()
    expect(chat.messages).toHaveLength(1)
  })

  it('删除其它会话不影响当前视图', async () => {
    vi.mocked(deleteSession).mockResolvedValue()
    const chat = useChatStore()
    chat.sessionId = 's-2'

    await chat.removeSession('s-1')

    expect(chat.sessionId).toBe('s-2')
  })

  it('loadSessions 拉取当前用户会话，失败时清空', async () => {
    vi.mocked(listSessions).mockResolvedValueOnce([SESSION])
    const chat = useChatStore()

    await chat.loadSessions()
    expect(chat.sessions).toHaveLength(1)
    expect(chat.loadingSessions).toBe(false)

    vi.mocked(listSessions).mockRejectedValueOnce(new Error('boom'))
    await chat.loadSessions()
    expect(chat.sessions).toHaveLength(0)
  })

  it('新对话会清空会话与消息', () => {
    const chat = useChatStore()
    chat.sessionId = 's-1'

    chat.newChat()

    expect(chat.sessionId).toBeNull()
    expect(chat.messages).toHaveLength(1)
  })
})
