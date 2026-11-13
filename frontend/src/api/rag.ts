import { getJson, postEventStream } from './http'

/**
 * 知识库：一个知识库对应后端 Milvus 里的一个集合。
 * embeddingModel 相同的知识库才能一起检索（不同模型的相似度分数不可比）。
 */
export interface KnowledgeBase {
  id: string
  name: string
  collectionName: string
  embeddingModel: string
  vectorDim: number
  description: string
  docCount: number
  /** 分块策略：fixed / paragraph / semantic；空串表示跟随全局配置 */
  chunkStrategy: string
  createdAt: string
}

export interface DocumentMeta {
  id: string
  /** 所属知识库 ID */
  kbId: string
  fileName: string
  chunkCount: number
  sizeBytes: number
  uploadedAt: string
}

/** 问答页"试试问"推荐问题（后台可动态配置，enabled=0 的不会返回） */
export interface SuggestedQuestion {
  id: string
  /** 按钮展示文本 */
  label: string
  /** 点击后实际发送的问题 */
  question: string
  /** lucide 图标名 */
  icon: string
  sortOrder: number
  enabled: boolean
  createdAt: string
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
  /** 参与检索的知识库；为空表示使用默认知识库 */
  kbIds?: string[]
  signal?: AbortSignal
}

/** 用户端可见的知识库列表 */
export function listKnowledgeBases(): Promise<KnowledgeBase[]> {
  return getJson<KnowledgeBase[]>('/rag/kbs')
}

/** 问答页"试试问"的推荐问题（只返回启用的，已按排序值升序） */
export function listSuggestedQuestions(): Promise<SuggestedQuestion[]> {
  return getJson<SuggestedQuestion[]>('/rag/suggested-questions')
}

/**
 * 文档列表：不传 kbId 时返回全部知识库的文档（侧边栏统计用）
 */
export function listDocuments(kbId?: string): Promise<DocumentMeta[]> {
  const query = kbId ? `?kbId=${encodeURIComponent(kbId)}` : ''
  return getJson<DocumentMeta[]>(`/rag/documents${query}`)
}

/**
 * RAG 流式问答（SSE）。
 * 后端事件：start -> delta（多次）-> done；出错时最后一个事件是 error。
 * 传 sessionId 时后端会把提问与回答写入对话记录表；用户身份由请求头令牌决定。
 */
export async function streamChat(
  question: string,
  handlers: StreamChatHandlers,
  options: StreamChatOptions = {},
): Promise<void> {
  await postEventStream(
    '/rag/chat/stream',
    {
      question,
      sessionId: options.sessionId,
      kbIds: options.kbIds && options.kbIds.length > 0 ? options.kbIds : undefined,
    },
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
