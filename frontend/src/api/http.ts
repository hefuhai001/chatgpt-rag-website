/**
 * 后端接口基地址：默认走 Vite 代理的 /api，可用 VITE_API_BASE 覆盖
 */
const BASE = import.meta.env.VITE_API_BASE ?? '/api'

async function toError(res: Response): Promise<Error> {
  try {
    const data: unknown = await res.json()
    if (data && typeof data === 'object' && 'message' in data) {
      return new Error(String((data as { message: unknown }).message))
    }
  } catch {
    // 响应不是 JSON，忽略
  }
  return new Error(`请求失败（HTTP ${res.status}）`)
}

export async function getJson<T>(path: string): Promise<T> {
  const res = await fetch(`${BASE}${path}`)
  if (!res.ok) throw await toError(res)
  return (await res.json()) as T
}

export async function postJson<T>(path: string, body: unknown): Promise<T> {
  const res = await fetch(`${BASE}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  if (!res.ok) throw await toError(res)
  return (await res.json()) as T
}

export async function postForm<T>(path: string, form: FormData): Promise<T> {
  const res = await fetch(`${BASE}${path}`, { method: 'POST', body: form })
  if (!res.ok) throw await toError(res)
  return (await res.json()) as T
}

/** 后端直接返回纯文本的接口（问答） */
export async function postText(path: string, body: unknown): Promise<string> {
  const res = await fetch(`${BASE}${path}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  })
  if (!res.ok) {
    const error = await toError(res)
    throw error
  }
  return res.text()
}

export async function del(path: string): Promise<void> {
  const res = await fetch(`${BASE}${path}`, { method: 'DELETE' })
  if (!res.ok) throw await toError(res)
}
