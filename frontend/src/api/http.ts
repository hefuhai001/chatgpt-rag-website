/**
 * 后端接口基地址：默认走 Vite 代理的 /api，可用 VITE_API_BASE 覆盖
 */
const BASE = import.meta.env.VITE_API_BASE ?? '/api'

/** 登录令牌在 localStorage 中的键名，与 stores/auth 共用 */
export const TOKEN_KEY = 'rag.token'

export function setAuthToken(token: string | null) {
  if (token) localStorage.setItem(TOKEN_KEY, token)
  else localStorage.removeItem(TOKEN_KEY)
}

export function getAuthToken(): string | null {
  return localStorage.getItem(TOKEN_KEY)
}

/** 有令牌时返回 Authorization 头，否则返回空对象（便于测试断言无多余头） */
function authHeaders(): Record<string, string> {
  const token = getAuthToken()
  return token ? { Authorization: `Bearer ${token}` } : {}
}

function hasHeader(headers: Record<string, string>) {
  return Object.keys(headers).length > 0
}

async function toError(res: Response): Promise<Error> {
  // 令牌失效：清掉本地令牌，避免后续请求继续带无效凭证
  if (res.status === 401) {
    setAuthToken(null)
  }
  try {
    const data: unknown = await res.json()
    if (data && typeof data === 'object' && 'message' in data) {
      return new Error(String((data as { message: unknown }).message))
    }
  } catch {
    // 响应不是 JSON，忽略
  }
  if (res.status === 401) {
    return new Error('登录已过期，请重新登录')
  }
  return new Error(`请求失败（HTTP ${res.status}）`)
}

export async function getJson<T>(path: string): Promise<T> {
  const headers = authHeaders()
  const res = hasHeader(headers)
    ? await fetch(`${BASE}${path}`, { headers })
    : await fetch(`${BASE}${path}`)
  if (!res.ok) throw await toError(res)
  return (await res.json()) as T
}

export async function postJson<T>(path: string, body: unknown): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...authHeaders() },
    body: JSON.stringify(body),
  })
  if (!res.ok) throw await toError(res)
  return (await res.json()) as T
}

export async function putJson<T>(path: string, body: unknown): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    method: 'PUT',
    headers: { 'Content-Type': 'application/json', ...authHeaders() },
    body: JSON.stringify(body),
  })
  if (!res.ok) throw await toError(res)
  return (await res.json()) as T
}

export async function patchJson<T>(path: string, body: unknown): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json', ...authHeaders() },
    body: JSON.stringify(body),
  })
  if (!res.ok) throw await toError(res)
  return (await res.json()) as T
}

export async function postForm<T>(path: string, form: FormData): Promise<T> {
  const headers = authHeaders()
  const res = hasHeader(headers)
    ? await fetch(`${BASE}${path}`, { method: 'POST', body: form, headers })
    : await fetch(`${BASE}${path}`, { method: 'POST', body: form })
  if (!res.ok) throw await toError(res)
  return (await res.json()) as T
}

export interface SseEvent {
  /** 事件名，对应后端 SseEmitter.event().name(...) */
  event: string
  /** data 字段（多行 data 会以 \n 拼接） */
  data: string
}

/**
 * POST 一个 text/event-stream 接口并逐个回调事件。
 * EventSource 只支持 GET，因此用 fetch + ReadableStream 手动解析 SSE 帧。
 */
export async function postEventStream(
  path: string,
  body: unknown,
  onEvent: (event: SseEvent) => void,
  signal?: AbortSignal,
): Promise<void> {
  const res = await fetch(`${BASE}${path}`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
      ...authHeaders(),
    },
    body: JSON.stringify(body),
    signal,
  })
  if (!res.ok) throw await toError(res)
  if (!res.body) throw new Error('当前浏览器不支持流式响应')

  const reader = res.body.getReader()
  const decoder = new TextDecoder()
  let buffer = ''

  const dispatch = (block: string) => {
    let event = 'message'
    const data: string[] = []
    for (const line of block.split('\n')) {
      if (line.startsWith('event:')) event = line.slice(6).trim()
      else if (line.startsWith('data:')) data.push(line.slice(5).replace(/^ /, ''))
    }
    // 没有 data 的块（例如心跳注释）直接忽略
    if (data.length) onEvent({ event, data: data.join('\n') })
  }

  try {
    for (;;) {
      const { done, value } = await reader.read()
      if (done) break
      buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n')

      let index = buffer.indexOf('\n\n')
      while (index >= 0) {
        const block = buffer.slice(0, index)
        buffer = buffer.slice(index + 2)
        if (block.trim()) dispatch(block)
        index = buffer.indexOf('\n\n')
      }
    }
  } finally {
    // 主动取消读取：调用方中断（AbortController）或解析抛错时，及时关闭底层连接
    await reader.cancel().catch(() => {})
    reader.releaseLock()
  }
}

/** 后端直接返回纯文本的接口（问答） */
export async function postText(path: string, body: unknown): Promise<string> {
  const res = await fetch(`${BASE}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', ...authHeaders() },
    body: JSON.stringify(body),
  })
  if (!res.ok) {
    const error = await toError(res)
    throw error
  }
  return res.text()
}

export async function del(path: string): Promise<void> {
  const headers = authHeaders()
  const res = hasHeader(headers)
    ? await fetch(`${BASE}${path}`, { method: 'DELETE', headers })
    : await fetch(`${BASE}${path}`, { method: 'DELETE' })
  if (!res.ok) throw await toError(res)
}
