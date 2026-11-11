import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { listDocuments, type DocumentMeta } from '@/api/rag'

/**
 * 知识库文档只读列表（用户端只用于侧边栏统计）
 * 上传 / 删除 / 清空属于后台操作，见 api/admin.ts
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
