import { del, getJson, postEventStream, postForm } from './http'

export interface DocumentMeta {
  id: string
  fileName: string
  chunkCount: number
  sizeBytes: number
  uploadedAt: string
}

/** 检索命中的知识库片段（后端已按相似度阈值过滤） */
export interface RagRef {
  /** 来源文件名 */
  source: string
  /** COSINE 相似度，越大越相似 */
  score: number
  /** 片段正文 */
  text: string
}

export interface StreamChatHandlers {
  /** 收到一段增量文本 */
  onDelta?: (text: string) => void
  /** 回答结束，带回引用片段（数量即 refs.length） */
  onDone?: (payload: { refs: RagRef[] }) => void
}

export interface StreamChatOptions {
  sessionId?: string | null
  userId?: string | null
  signal?: AbortSignal
}

export function listDocuments(): Promise<DocumentMeta[]> {
  return getJson<DocumentMeta[]>('/rag/documents')
}

export function uploadDocument(file: File): Promise<DocumentMeta> {
  const form = new FormData()
  form.append('file', file)
  return postForm<DocumentMeta>('/rag/documents', form)
}

export function deleteDocument(id: string): Promise<void> {
  return del(`/rag/documents/${encodeURIComponent(id)}`)
}

export function clearDocuments(): Promise<void> {
  return del('/rag/documents')
}

/**
 * RAG 流式问答（SSE）。
 * 后端事件：start -> delta（多次）-> done；出错时最后一个事件是 error。
 * 传 sessionId 时后端会把提问与回答写入对话记录表。
 */
export async function streamChat(
  question: string,
  handlers: StreamChatHandlers,
  options: StreamChatOptions = {},
): Promise<void> {
  await postEventStream(
    '/rag/chat/stream',
    { question, sessionId: options.sessionId, userId: options.userId },
    ({ event, data }) => {
      if (event === 'delta') {
        const payload = JSON.parse(data) as { content?: string }
        if (payload.content) handlers.onDelta?.(payload.content)
        return
      }
      if (event === 'done') {
        const payload = JSON.parse(data) as { refs?: RagRef[] }
        handlers.onDone?.({ refs: payload.refs ?? [] })
        return
      }
      if (event === 'error') {
        const payload = JSON.parse(data) as { message?: string }
        throw new Error(payload.message || '回答生成失败，请稍后重试')
      }
      // start 事件无需处理
    },
    options.signal,
  )
}
