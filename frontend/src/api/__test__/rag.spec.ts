import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('../http', () => ({
  getJson: vi.fn(),
  postEventStream: vi.fn(),
}))

import { getJson, postEventStream } from '../http'
import {
  listDocuments,
  listKnowledgeBases,
  listSuggestedQuestions,
  streamChat,
  type RagRef,
  type StreamChatHandlers,
} from '../rag'

const REFS: RagRef[] = [{ source: 'manual.pdf', score: 0.92, text: '答案片段' }]

/** 让 postEventStream 同步回放一串 SSE 事件，模拟真实分帧后的回调 */
function mockEvents(events: Array<{ event: string; data: string }>) {
  vi.mocked(postEventStream).mockImplementation(async (_path, _body, onEvent) => {
    for (const event of events) onEvent(event)
  })
}

function lastStreamCall() {
  return vi.mocked(postEventStream).mock.calls[0]
}

describe('api/rag', () => {
  beforeEach(() => {
    vi.mocked(getJson).mockReset()
    vi.mocked(postEventStream).mockReset()
  })

  it('listKnowledgeBases 请求知识库列表', async () => {
    await listKnowledgeBases()

    expect(getJson).toHaveBeenCalledWith('/rag/kbs')
  })

  it('listSuggestedQuestions 请求启用的推荐问题', async () => {
    await listSuggestedQuestions()

    expect(getJson).toHaveBeenCalledWith('/rag/suggested-questions')
  })

  it('listDocuments 不传 kbId 时不带查询串', async () => {
    await listDocuments()

    expect(getJson).toHaveBeenCalledWith('/rag/documents')
  })

  it('listDocuments 传空字符串时同样不带查询串', async () => {
    await listDocuments('')

    expect(getJson).toHaveBeenCalledWith('/rag/documents')
  })

  it('listDocuments 对 kbId 做 URL 编码', async () => {
    await listDocuments('kb default/1')

    expect(getJson).toHaveBeenCalledWith('/rag/documents?kbId=kb%20default%2F1')
  })

  it('streamChat 组装请求体，缺省的 sessionId 与空 kbIds 不带入', async () => {
    mockEvents([])

    await streamChat('你好', {})

    const call = lastStreamCall()
    expect(call?.[0]).toBe('/rag/chat/stream')
    expect(call?.[1]).toEqual({ question: '你好', sessionId: undefined, kbIds: undefined })
    expect(call?.[3]).toBeUndefined()
  })

  it('streamChat 透传 sessionId、非空 kbIds 与取消信号', async () => {
    mockEvents([])
    const signal = new AbortController().signal

    await streamChat('问题', {}, { sessionId: 's-1', kbIds: ['kb-1', 'kb-2'], signal })

    const call = lastStreamCall()
    expect(call?.[1]).toEqual({
      question: '问题',
      sessionId: 's-1',
      kbIds: ['kb-1', 'kb-2'],
    })
    expect(call?.[3]).toBe(signal)
  })

  it('streamChat 把 start / delta / done 分发给对应回调', async () => {
    mockEvents([
      { event: 'start', data: '{}' },
      { event: 'delta', data: JSON.stringify({ content: '你' }) },
      { event: 'delta', data: JSON.stringify({ content: '好' }) },
      { event: 'done', data: JSON.stringify({ refs: REFS }) },
    ])
    const handlers: StreamChatHandlers = { onDelta: vi.fn(), onDone: vi.fn() }

    await streamChat('问题', handlers)

    expect(handlers.onDelta).toHaveBeenCalledTimes(2)
    expect(handlers.onDelta).toHaveBeenNthCalledWith(1, '你')
    expect(handlers.onDelta).toHaveBeenNthCalledWith(2, '好')
    expect(handlers.onDone).toHaveBeenCalledWith({ refs: REFS })
  })

  it('done 事件缺少 refs 时回退为空数组', async () => {
    mockEvents([{ event: 'done', data: '{}' }])
    const onDone = vi.fn()

    await streamChat('问题', { onDone })

    expect(onDone).toHaveBeenCalledWith({ refs: [] })
  })

  it('delta 内容为空时跳过回调，未知事件直接忽略', async () => {
    mockEvents([
      { event: 'delta', data: '{}' },
      { event: 'delta', data: JSON.stringify({ content: '' }) },
      { event: 'message', data: '{}' },
    ])
    const onDelta = vi.fn()

    await streamChat('问题', { onDelta })

    expect(onDelta).not.toHaveBeenCalled()
  })

  it('不传 handlers 时也能安全消费事件', async () => {
    mockEvents([{ event: 'delta', data: '{"content":"你好"}' }, { event: 'done', data: '{}' }])

    await expect(streamChat('问题', {})).resolves.toBeUndefined()
  })

  it('error 事件抛出后端 message', async () => {
    mockEvents([{ event: 'error', data: JSON.stringify({ message: '模型调用失败' }) }])

    await expect(streamChat('问题', {})).rejects.toThrow('模型调用失败')
  })

  it('error 事件没有 message 时使用兜底文案', async () => {
    mockEvents([{ event: 'error', data: '{}' }])

    await expect(streamChat('问题', {})).rejects.toThrow('回答生成失败，请稍后重试')
  })

  it('底层流异常时原样透传', async () => {
    vi.mocked(postEventStream).mockRejectedValue(new Error('连接已断开'))

    await expect(streamChat('问题', {})).rejects.toThrow('连接已断开')
  })

  it('接口返回值原样透传给调用方', async () => {
    vi.mocked(getJson).mockResolvedValue([{ id: 'kb-1' }] as never)

    await expect(listKnowledgeBases()).resolves.toEqual([{ id: 'kb-1' }])
  })
})
