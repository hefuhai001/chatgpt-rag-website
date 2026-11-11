import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import {
  del,
  getAuthToken,
  getJson,
  postEventStream,
  postForm,
  postJson,
  postText,
  setAuthToken,
  type SseEvent,
} from '../http'

const fetchMock = vi.fn()

function jsonResponse(body: unknown, init: { ok?: boolean; status?: number } = {}) {
  return {
    ok: init.ok ?? true,
    status: init.status ?? 200,
    json: async () => body,
    text: async () => (typeof body === 'string' ? body : JSON.stringify(body)),
  } as unknown as Response
}

/** 构造一个分块返回 text/event-stream 的响应 */
function sseResponse(chunks: string[], init: { ok?: boolean; status?: number } = {}) {
  const encoder = new TextEncoder()
  return {
    ok: init.ok ?? true,
    status: init.status ?? 200,
    body: new ReadableStream<Uint8Array>({
      start(controller) {
        for (const chunk of chunks) controller.enqueue(encoder.encode(chunk))
        controller.close()
      },
    }),
  } as unknown as Response
}

describe('api/http', () => {
  beforeEach(() => {
    localStorage.clear()
    fetchMock.mockReset()
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('getJson 返回解析后的 JSON', async () => {
    fetchMock.mockResolvedValue(jsonResponse([{ id: 'd-1' }]))

    await expect(getJson('/rag/documents')).resolves.toEqual([{ id: 'd-1' }])
    expect(fetchMock).toHaveBeenCalledWith('/api/rag/documents')
  })

  it('postJson 带上 JSON 请求头与序列化后的 body', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ id: 'u-1' }))

    await postJson('/users/login', { username: 'alice' })

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/users/login')
    expect(init.method).toBe('POST')
    expect(init.headers).toEqual({ 'Content-Type': 'application/json' })
    expect(init.body).toBe(JSON.stringify({ username: 'alice' }))
  })

  it('非 2xx 时抛出后端 message', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ message: '用户名或密码错误' }, { ok: false, status: 400 }),
    )

    await expect(getJson('/users/u-1')).rejects.toThrow('用户名或密码错误')
  })

  it('错误响应不是 JSON 时回退为 HTTP 状态码提示', async () => {
    fetchMock.mockResolvedValue({
      ok: false,
      status: 500,
      json: async () => {
        throw new Error('not json')
      },
    } as unknown as Response)

    await expect(getJson('/rag/documents')).rejects.toThrow('请求失败（HTTP 500）')
  })

  it('postText 直接返回纯文本（问答接口）', async () => {
    fetchMock.mockResolvedValue(jsonResponse('这是答案'))

    await expect(postText('/rag/chat', { question: '你好' })).resolves.toBe('这是答案')
  })

  it('postEventStream 逐帧解析 SSE（含跨块粘包）', async () => {
    fetchMock.mockResolvedValue(
      sseResponse([
        'event:start\r\ndata:{}\r\n\r\n',
        'event:delta\ndata:{"content":"你',
        '好"}\n\n',
        '\n\n',
        'event:done\ndata:{"refsCount":2}\n\n',
      ]),
    )
    const events: SseEvent[] = []

    await postEventStream('/rag/chat/stream', { question: '你好' }, (event) => events.push(event))

    expect(events).toEqual([
      { event: 'start', data: '{}' },
      { event: 'delta', data: '{"content":"你好"}' },
      { event: 'done', data: '{"refsCount":2}' },
    ])

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/rag/chat/stream')
    expect(init.method).toBe('POST')
    expect(init.headers).toEqual({
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
    })
  })

  it('postEventStream 在非 2xx 时抛出后端 message', async () => {
    fetchMock.mockResolvedValue(
      jsonResponse({ message: 'question 不能为空' }, { ok: false, status: 400 }),
    )

    await expect(
      postEventStream('/rag/chat/stream', { question: '' }, () => {}),
    ).rejects.toThrow('question 不能为空')
  })

  it('postForm 使用 FormData 且不设置 Content-Type', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ id: 'd-1' }))
    const form = new FormData()

    await postForm('/rag/documents', form)

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/rag/documents')
    expect(init.body).toBe(form)
    expect(init.headers).toBeUndefined()
  })

  it('有令牌时自动注入 Authorization 头', async () => {
    localStorage.setItem('rag.token', 't-123')
    fetchMock.mockResolvedValue(jsonResponse({ id: 'u-1' }))

    await getJson('/users/me')

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/users/me')
    expect(init.headers).toEqual({ Authorization: 'Bearer t-123' })
  })

  it('401 时清除本地令牌并提示重新登录', async () => {
    setAuthToken('expired')
    fetchMock.mockResolvedValue(
      jsonResponse({ message: '未登录或登录已过期，请重新登录' }, { ok: false, status: 401 }),
    )

    await expect(getJson('/sessions')).rejects.toThrow('未登录或登录已过期，请重新登录')
    expect(getAuthToken()).toBeNull()
  })

  it('del 成功时静默返回，失败时抛错', async () => {
    fetchMock.mockResolvedValueOnce({ ok: true, status: 200 } as Response)
    await expect(del('/sessions/s-1')).resolves.toBeUndefined()

    fetchMock.mockResolvedValueOnce(
      jsonResponse({ message: '会话不存在：s-1' }, { ok: false, status: 400 }),
    )
    await expect(del('/sessions/s-1')).rejects.toThrow('会话不存在：s-1')
  })
})
