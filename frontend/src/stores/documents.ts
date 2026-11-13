import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import {
  listDocuments,
  listKnowledgeBases,
  type DocumentMeta,
  type KnowledgeBase,
} from '@/api/rag'

/**
 * 知识库只读视图（用户端用于侧边栏统计与问答页的知识库选择器）
 * 上传 / 删除 / 清空属于后台操作，见 api/admin.ts
 */
export const useDocumentsStore = defineStore('documents', () => {
  const documents = ref<DocumentMeta[]>([])
  const knowledgeBases = ref<KnowledgeBase[]>([])
  const loading = ref(false)

  const totalChunks = computed(() =>
    documents.value.reduce((sum, doc) => sum + (doc.chunkCount || 0), 0),
  )

  async function load() {
    loading.value = true
    try {
      const [kbs, docs] = await Promise.all([listKnowledgeBases(), listDocuments()])
      knowledgeBases.value = kbs ?? []
      documents.value = docs ?? []
    } catch {
      knowledgeBases.value = []
      documents.value = []
    } finally {
      loading.value = false
    }
  }

  return { documents, knowledgeBases, loading, totalChunks, load }
})
