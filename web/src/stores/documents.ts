import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { listDocuments, type DocumentMeta } from '@/api/rag'

/**
 * 知识库文档列表（侧边栏与文档管理页共用）
 */
export const useDocumentsStore = defineStore('documents', () => {
  const documents = ref<DocumentMeta[]>([])
  const loading = ref(false)

  const totalChunks = computed(() =>
    documents.value.reduce((sum, doc) => sum + (doc.chunkCount || 0), 0),
  )

  async function load() {
    loading.value = true
    try {
      documents.value = await listDocuments()
    } catch {
      documents.value = []
    } finally {
      loading.value = false
    }
  }

  return { documents, loading, totalChunks, load }
})
