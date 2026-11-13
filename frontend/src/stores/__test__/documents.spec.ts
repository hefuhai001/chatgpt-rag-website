import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api/rag', () => ({
  listKnowledgeBases: vi.fn(),
  listDocuments: vi.fn(),
}))

import { listDocuments, listKnowledgeBases, type DocumentMeta, type KnowledgeBase } from '@/api/rag'
import { useDocumentsStore } from '../documents'

const DOC: DocumentMeta = {
  id: 'd-1',
  kbId: 'kb-default',
  fileName: 'manual.pdf',
  chunkCount: 36,
  sizeBytes: 1147946,
  uploadedAt: '2026-11-08T22:57:55.360+08:00',
}

const KB: KnowledgeBase = {
  id: 'kb-default',
  name: '默认知识库',
  collectionName: 'pdf_rag_collection',
  embeddingModel: 'text-embedding-v4',
  vectorDim: 1024,
  description: '',
  docCount: 2,
  chunkStrategy: '',
  createdAt: '2026-11-08T22:57:55.360+08:00',
}

describe('stores/documents', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.mocked(listDocuments).mockReset()
    vi.mocked(listKnowledgeBases).mockReset()
    vi.mocked(listKnowledgeBases).mockResolvedValue([])
  })

  it('load 后统计分块总数并带回知识库列表', async () => {
    vi.mocked(listKnowledgeBases).mockResolvedValue([KB, { ...KB, id: 'kb-2', name: '产品手册' }])
    vi.mocked(listDocuments).mockResolvedValue([
      DOC,
      { ...DOC, id: 'd-2', chunkCount: 14 },
    ])
    const documents = useDocumentsStore()

    await documents.load()

    expect(documents.documents).toHaveLength(2)
    expect(documents.knowledgeBases).toHaveLength(2)
    expect(documents.totalChunks).toBe(50)
    expect(documents.loading).toBe(false)
  })

  it('接口失败时清空列表且不抛错', async () => {
    vi.mocked(listDocuments).mockRejectedValue(new Error('boom'))
    const documents = useDocumentsStore()

    await documents.load()

    expect(documents.documents).toEqual([])
    expect(documents.knowledgeBases).toEqual([])
    expect(documents.totalChunks).toBe(0)
    expect(documents.loading).toBe(false)
  })
})
