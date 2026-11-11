import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api/rag', () => ({
  listDocuments: vi.fn(),
  uploadDocument: vi.fn(),
  deleteDocument: vi.fn(),
  clearDocuments: vi.fn(),
  chat: vi.fn(),
}))

import { listDocuments, type DocumentMeta } from '@/api/rag'
import { useDocumentsStore } from '../documents'

const DOC: DocumentMeta = {
  id: 'd-1',
  fileName: 'manual.pdf',
  chunkCount: 36,
  sizeBytes: 1147946,
  uploadedAt: '2026-11-08T22:57:55.360+08:00',
}

describe('stores/documents', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    vi.mocked(listDocuments).mockReset()
  })

  it('load 后统计分块总数', async () => {
    vi.mocked(listDocuments).mockResolvedValue([
      DOC,
      { ...DOC, id: 'd-2', chunkCount: 14 },
    ])
    const documents = useDocumentsStore()

    await documents.load()

    expect(documents.documents).toHaveLength(2)
    expect(documents.totalChunks).toBe(50)
    expect(documents.loading).toBe(false)
  })

  it('接口失败时清空列表且不抛错', async () => {
    vi.mocked(listDocuments).mockRejectedValue(new Error('boom'))
    const documents = useDocumentsStore()

    await documents.load()

    expect(documents.documents).toEqual([])
    expect(documents.totalChunks).toBe(0)
    expect(documents.loading).toBe(false)
  })
})
