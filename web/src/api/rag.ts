import { del, getJson, postForm, postText } from './http'

export interface DocumentMeta {
  id: string
  fileName: string
  chunkCount: number
  sizeBytes: number
  uploadedAt: string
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
 * RAG 问答，后端返回纯文本答案。
 * 传 sessionId 时后端会把提问与回答写入对话记录表。
 */
export function chat(
  question: string,
  sessionId?: string | null,
  userId?: string | null,
): Promise<string> {
  return postText('/rag/chat', { question, sessionId, userId })
}
