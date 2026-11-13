import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import {
  TOKEN_KEY,
  del,
  getAuthToken,
  getJson,
  patchJson,
  postEventStream,
  postForm,
  postText,
  putJson,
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

/** 可观测 cancel / releaseLock 的 SSE reader，用于验证连接总能被关闭 */
function makeReader(chunks: string[]) {
  const encoder = new TextEncoder()
  let index = 0
  const cancel = vi.fn(async () => undefined)
  const releaseLock = vi.fn()
  const reader = {
    read: vi.fn(async () => {
      const chunk = chunks[index]
      if (chunk === undefined) return { done: true, value: undefined }
      index += 1
      return { done: false, value: encoder.encode(chunk) }
    }),
    cancel,
    releaseLock,
  }
  return reader
}

function streamResponse(reader: ReturnType<typeof makeReader>) {
  return {
    ok: true,
    status: 200,
    body: { getReader: () => reader },
  } as unknown as Response
}

function lastFetchCall(): [string, RequestInit] {
  return fetchMock.mock.calls[0] as [string, RequestInit]
}

describe('api/http 边界场景', () => {
  beforeEach(() => {
    localStorage.clear()
    fetchMock.mockReset()
    vi.stubGlobal('fetch', fetchMock)
  })

  afterEach(() => {
    vi.unstubAllGlobals()
  })

  it('putJson 使用 PUT 并序列化 body', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ id: 'kb-1' }))

    await expect(putJson('/admin/kbs/kb-1', { name: '新名称' })).resolves.toEqual({ id: 'kb-1' })

    const [url, init] = lastFetchCall()
    expect(url).toBe('/api/admin/kbs/kb-1')
    expect(init.method).toBe('PUT')
    expect(init.headers).toEqual({ 'Content-Type': 'application/json' })
    expect(init.body).toBe(JSON.stringify({ name: '新名称' }))
  })

  it('patchJson 使用 PATCH 并序列化 body', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ id: 'q-1' }))

    await expect(patchJson('/admin/suggested-questions/q-1', { enabled: false })).resolves.toEqual({
      id: 'q-1',
    })

    const [url, init] = lastFetchCall()
    expect(url).toBe('/api/admin/suggested-questions/q-1')
    expect(init.method).toBe('PATCH')
    expect(init.headers).toEqual({ 'Content-Type': 'application/json' })
    expect(init.body).toBe(JSON.stringify({ enabled: false }))
  })

  it('有令牌时 putJson 与 patchJson 都注入 Authorization', async () => {
    setAuthToken('t-123')
    fetchMock.mockResolvedValue(jsonResponse({}))

    await putJson('/admin/users/u-1/enabled', { enabled: true })
    await patchJson('/admin/users/u-1/roles', { roles: ['ADMIN'] })

    const [, first] = fetchMock.mock.calls[0] as [string, RequestInit]
    const [, second] = fetchMock.mock.calls[1] as [string, RequestInit]
    for (const init of [first, second]) {
      expect(init.headers).toEqual({
        'Content-Type': 'application/json',
        Authorization: 'Bearer t-123',
      })
    }
  })

  it('有令牌时 postText、postForm 与 del 都注入 Authorization', async () => {
    setAuthToken('t-123')
    fetchMock.mockResolvedValue(jsonResponse('答案'))
    await postText('/rag/chat', { question: '你好' })

    fetchMock.mockResolvedValue(jsonResponse({ id: 'd-1' }))
    await postForm('/admin/documents', new FormData())

    fetchMock.mockResolvedValue({ ok: true, status: 200 } as Response)
    await del('/sessions/s-1')

    const [, textInit] = fetchMock.mock.calls[0] as [string, RequestInit]
    const [, formInit] = fetchMock.mock.calls[1] as [string, RequestInit]
    const [, delInit] = fetchMock.mock.calls[2] as [string, RequestInit]
    expect(textInit.headers).toEqual({
      'Content-Type': 'application/json',
      Authorization: 'Bearer t-123',
    })
    expect(formInit.headers).toEqual({ Authorization: 'Bearer t-123' })
    expect(formInit.body).toBeInstanceOf(FormData)
    expect(delInit.headers).toEqual({ Authorization: 'Bearer t-123' })
    expect(delInit.method).toBe('DELETE')
  })

  it('401 且响应不是 JSON 时清除令牌并给出过期提示', async () => {
    setAuthToken('expired')
    fetchMock.mockResolvedValue({
      ok: false,
      status: 401,
      json: async () => {
        throw new Error('not json')
      },
    } as unknown as Response)

    await expect(getJson('/sessions')).rejects.toThrow('登录已过期，请重新登录')
    expect(getAuthToken()).toBeNull()
  })

  it('错误响应是 JSON 但没有 message 时回退为状态码提示', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ detail: 'forbidden' }, { ok: false, status: 403 }))

    await expect(getJson('/admin/users')).rejects.toThrow('请求失败（HTTP 403）')
  })

  it('postText 失败时抛出后端 message', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ message: '问题不能为空' }, { ok: false, status: 400 }))

    await expect(postText('/rag/chat', { question: '' })).rejects.toThrow('问题不能为空')
  })

  it('postForm 失败时抛出后端 message', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ message: '仅支持 PDF' }, { ok: false, status: 400 }))

    await expect(postForm('/admin/documents', new FormData())).rejects.toThrow('仅支持 PDF')
  })

  it('postEventStream 处理多行 data、默认事件名、CRLF 与心跳注释', async () => {
    const reader = makeReader([
      ': ping\r\n\r\n',
      'data:第一行\r\ndata: 第二行\r\n\r\n',
      'event:delta\ndata:{"content":"好"}\n\n',
      'event:done\ndata:未闭合',
    ])
    fetchMock.mockResolvedValue(streamResponse(reader))
    const events: SseEvent[] = []

    await postEventStream('/rag/chat/stream', { question: '你好' }, (event) => events.push(event))

    expect(events).toEqual([
      { event: 'message', data: '第一行\n第二行' },
      { event: 'delta', data: '{"content":"好"}' },
    ])
    expect(reader.cancel).toHaveBeenCalledTimes(1)
    expect(reader.releaseLock).toHaveBeenCalledTimes(1)
  })

  it('postEventStream 没有响应体时明确报错', async () => {
    fetchMock.mockResolvedValue({ ok: true, status: 200 } as Response)

    await expect(postEventStream('/rag/chat/stream', {}, () => {})).rejects.toThrow(
      '当前浏览器不支持流式响应',
    )
  })

  it('postEventStream 透传 signal、body 与流式请求头', async () => {
    setAuthToken('t-123')
    fetchMock.mockResolvedValue(streamResponse(makeReader([])))
    const signal = new AbortController().signal

    await postEventStream('/rag/chat/stream', { question: '你好' }, () => {}, signal)

    const [url, init] = lastFetchCall()
    expect(url).toBe('/api/rag/chat/stream')
    expect(init.method).toBe('POST')
    expect(init.body).toBe(JSON.stringify({ question: '你好' }))
    expect(init.signal).toBe(signal)
    expect(init.headers).toEqual({
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      Authorization: 'Bearer t-123',
    })
  })

  it('事件回调抛错时仍然关闭底层 reader', async () => {
    const reader = makeReader(['event:error\ndata:oops\n\n'])
    fetchMock.mockResolvedValue(streamResponse(reader))

    await expect(
      postEventStream('/rag/chat/stream', {}, () => {
        throw new Error('回调失败')
      }),
    ).rejects.toThrow('回调失败')

    expect(reader.cancel).toHaveBeenCalledTimes(1)
    expect(reader.releaseLock).toHaveBeenCalledTimes(1)
  })

  it('令牌的读写使用约定键名', () => {
    expect(TOKEN_KEY).toBe('rag.token')
    setAuthToken('t-1')
    expect(getAuthToken()).toBe('t-1')
    expect(localStorage.getItem(TOKEN_KEY)).toBe('t-1')

    setAuthToken(null)
    expect(getAuthToken()).toBeNull()
    expect(localStorage.getItem(TOKEN_KEY)).toBeNull()
  })
})
