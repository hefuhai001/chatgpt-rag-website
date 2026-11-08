import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { del, getJson, postForm, postJson, postText } from './http'

const fetchMock = vi.fn()

function jsonResponse(body: unknown, init: { ok?: boolean; status?: number } = {}) {
  return {
    ok: init.ok ?? true,
    status: init.status ?? 200,
    json: async () => body,
    text: async () => (typeof body === 'string' ? body : JSON.stringify(body)),
  } as unknown as Response
}

describe('api/http', () => {
  beforeEach(() => {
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

  it('postForm 使用 FormData 且不设置 Content-Type', async () => {
    fetchMock.mockResolvedValue(jsonResponse({ id: 'd-1' }))
    const form = new FormData()

    await postForm('/rag/documents', form)

    const [url, init] = fetchMock.mock.calls[0] as [string, RequestInit]
    expect(url).toBe('/api/rag/documents')
    expect(init.body).toBe(form)
    expect(init.headers).toBeUndefined()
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
