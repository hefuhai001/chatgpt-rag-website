import { del, getJson, postJson } from './http'

export interface ChatSession {
  id: string
  userId: string
  title: string
  messageCount: number
  createdAt: string
  updatedAt: string
}

export interface ChatMessage {
  id: string
  sessionId: string
  userId: string
  role: 'user' | 'assistant'
  content: string
  /** 检索命中的知识库片段（JSON 数组字符串），仅 assistant 消息有值 */
  refs: string | null
  createdAt: string
}

/** 当前登录用户的会话列表（用户身份由请求头令牌决定） */
export function listSessions(): Promise<ChatSession[]> {
  return getJson<ChatSession[]>('/sessions')
}

export function createSession(title?: string): Promise<ChatSession> {
  return postJson<ChatSession>('/sessions', { title })
}

export function listMessages(sessionId: string): Promise<ChatMessage[]> {
  return getJson<ChatMessage[]>(`/sessions/${encodeURIComponent(sessionId)}/messages`)
}

export function deleteSession(sessionId: string): Promise<void> {
  return del(`/sessions/${encodeURIComponent(sessionId)}`)
}
