<script setup lang="ts">
import { ref } from 'vue'

import { clearDocuments, deleteDocument, uploadDocument, type DocumentMeta } from '@/api/rag'
import { useDocumentsStore } from '@/stores/documents'

const documents = useDocumentsStore()

const fileInput = ref<HTMLInputElement | null>(null)
const uploading = ref(false)
const uploadName = ref('')
const deletingId = ref('')
const dragging = ref(false)
const notice = ref<{ ok: boolean; text: string } | null>(null)

function pickFile() {
  fileInput.value?.click()
}

function onSelect(event: Event) {
  const target = event.target as HTMLInputElement
  const file = target.files?.[0]
  if (file) void upload(file)
  target.value = ''
}

function onDrop(event: DragEvent) {
  dragging.value = false
  const file = event.dataTransfer?.files?.[0]
  if (file) void upload(file)
}

async function upload(file: File) {
  if (uploading.value) return
  if (!file.name.toLowerCase().endsWith('.pdf')) {
    notice.value = { ok: false, text: '仅支持 PDF 文件' }
    return
  }

  uploading.value = true
  uploadName.value = file.name
  notice.value = null

  try {
    const data = await uploadDocument(file)
    notice.value = {
      ok: true,
      text: `《${data.fileName}》已入库，共 ${data.chunkCount} 个分块`,
    }
    await documents.load()
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '上传失败' }
  } finally {
    uploading.value = false
    uploadName.value = ''
  }
}

async function removeDocument(doc: DocumentMeta) {
  if (!confirm(`确定删除《${doc.fileName}》？该文档的 ${doc.chunkCount} 个分块会从知识库中移除。`)) {
    return
  }
  deletingId.value = doc.id
  try {
    await deleteDocument(doc.id)
    notice.value = { ok: true, text: `已删除《${doc.fileName}》` }
    await documents.load()
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '删除失败' }
  } finally {
    deletingId.value = ''
  }
}

async function clearKnowledgeBase() {
  if (!documents.documents.length) return
  if (!confirm('确定清空知识库？所有已入库文档都会从 Milvus 中删除，且不可恢复。')) return
  try {
    await clearDocuments()
    notice.value = { ok: true, text: '知识库已清空' }
    await documents.load()
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '清空失败' }
  }
}

function formatSize(bytes: number | null | undefined) {
  if (bytes === null || bytes === undefined) return '-'
  if (bytes < 1024) return bytes + ' B'
  if (bytes < 1024 * 1024) return (bytes / 1024).toFixed(1) + ' KB'
  return (bytes / 1024 / 1024).toFixed(1) + ' MB'
}

function formatTime(iso: string) {
  if (!iso) return '-'
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return iso
  const p = (n: number) => String(n).padStart(2, '0')
  return (
    d.getFullYear() +
    '-' +
    p(d.getMonth() + 1) +
    '-' +
    p(d.getDate()) +
    ' ' +
    p(d.getHours()) +
    ':' +
    p(d.getMinutes())
  )
}
</script>

<template>
  <div class="relative z-10 flex-1 overflow-x-hidden overflow-y-auto px-6 py-8 lg:px-10">
    <div class="mx-auto w-full max-w-4xl space-y-6">
      <!-- 上传 -->
      <section class="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
        <h2 class="text-base font-semibold text-slate-800">上传文档</h2>
        <p class="mt-1 text-xs text-slate-400">
          上传 PDF 后会自动解析、分块、向量化并写入 Milvus 知识库；同名文件会覆盖旧版本
        </p>

        <input
          ref="fileInput"
          type="file"
          accept="application/pdf,.pdf"
          class="hidden"
          :disabled="uploading"
          @change="onSelect"
        />
        <div
          class="mt-5 flex cursor-pointer flex-col items-center justify-center rounded-2xl border-2 border-dashed px-6 py-10 text-center transition"
          :class="
            dragging
              ? 'border-primary-400 bg-primary-50'
              : 'border-slate-200 bg-slate-50 hover:border-primary-300 hover:bg-primary-50/40'
          "
          @click="!uploading && pickFile()"
          @dragover.prevent="dragging = true"
          @dragleave.prevent="dragging = false"
          @drop.prevent="onDrop"
        >
          <span
            class="flex h-12 w-12 items-center justify-center rounded-full bg-white text-primary-500 shadow-sm ring-1 ring-slate-200"
          >
            <span
              v-icon="'upload-cloud'"
              class="inline-flex h-6 w-6 [&>svg]:h-full [&>svg]:w-full"
            ></span>
          </span>
          <p class="mt-3 text-sm font-medium text-slate-700">点击选择 PDF，或把文件拖到这里</p>
          <p class="mt-1 text-xs text-slate-400">单个文件最大 50MB</p>
        </div>

        <div
          v-if="uploading"
          class="mt-4 flex items-center gap-2 rounded-xl bg-primary-50 px-4 py-3 text-sm break-words text-primary-700"
        >
          <span
            v-icon="'loader-circle'"
            class="inline-flex h-4 w-4 shrink-0 animate-spin [&>svg]:h-full [&>svg]:w-full"
          ></span>
          正在解析并向量化 {{ uploadName }}，请稍候…
        </div>
        <div
          v-else-if="notice"
          class="mt-4 flex items-start gap-2 rounded-xl px-4 py-3 text-sm"
          :class="notice.ok ? 'bg-primary-50 text-primary-700' : 'bg-rose-50 text-rose-600'"
        >
          <span
            v-icon="notice.ok ? 'circle-check' : 'alert-triangle'"
            class="mt-0.5 inline-flex h-4 w-4 shrink-0 [&>svg]:h-full [&>svg]:w-full"
          ></span>
          <span class="min-w-0 break-words">{{ notice.text }}</span>
        </div>
      </section>

      <!-- 列表 -->
      <section class="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
        <header class="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 px-6 py-4">
          <div class="flex items-center gap-2">
            <h2 class="text-base font-semibold text-slate-800">已入库文档</h2>
            <span class="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs text-slate-500">
              {{ documents.documents.length }} 篇 · {{ documents.totalChunks }} 分块
            </span>
          </div>
          <div class="flex items-center gap-2">
            <button
              type="button"
              :disabled="documents.loading || uploading"
              class="flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3.5 py-2 text-xs font-medium text-slate-600 transition hover:border-primary-300 hover:text-primary-700 disabled:opacity-50"
              @click="documents.load()"
            >
              <span v-icon="'refresh-cw'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
              刷新
            </button>
            <button
              type="button"
              :disabled="!documents.documents.length || uploading"
              class="flex items-center gap-1.5 rounded-lg border border-rose-200 bg-white px-3.5 py-2 text-xs font-medium text-rose-600 transition hover:bg-rose-50 disabled:cursor-not-allowed disabled:opacity-40"
              @click="clearKnowledgeBase"
            >
              <span v-icon="'trash-2'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
              清空
            </button>
          </div>
        </header>

        <div
          v-if="documents.loading"
          class="flex items-center justify-center gap-2 px-6 py-12 text-sm text-slate-400"
        >
          <span
            v-icon="'loader-circle'"
            class="inline-flex h-4 w-4 animate-spin [&>svg]:h-full [&>svg]:w-full"
          ></span>
          加载中…
        </div>

        <div
          v-else-if="!documents.documents.length"
          class="flex flex-col items-center px-6 py-14 text-center"
        >
          <span v-icon="'inbox'" class="inline-flex h-10 w-10 text-slate-300 [&>svg]:h-full [&>svg]:w-full"></span>
          <p class="mt-3 text-sm font-medium text-slate-500">知识库还是空的</p>
          <p class="mt-1 text-xs text-slate-400">上传一个 PDF 就能开始问答了</p>
        </div>

        <ul v-else class="divide-y divide-slate-100">
          <li
            v-for="doc in documents.documents"
            :key="doc.id"
            class="flex items-center gap-3 px-4 py-4 transition hover:bg-slate-50/70 sm:gap-4 sm:px-6"
          >
            <span
              class="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-primary-50 text-primary-600"
            >
              <span v-icon="'file-text'" class="inline-flex h-5 w-5 [&>svg]:h-full [&>svg]:w-full"></span>
            </span>
            <div class="min-w-0 flex-1">
              <p class="truncate text-sm font-medium text-slate-700">{{ doc.fileName }}</p>
              <p class="mt-0.5 truncate text-xs text-slate-400">
                {{ doc.chunkCount }} 分块 · {{ formatSize(doc.sizeBytes) }} ·
                {{ formatTime(doc.uploadedAt) }}
              </p>
            </div>
            <button
              type="button"
              :disabled="deletingId === doc.id"
              class="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg text-slate-400 transition hover:bg-rose-50 hover:text-rose-600 disabled:opacity-40"
              @click="removeDocument(doc)"
            >
              <span
                v-icon="deletingId === doc.id ? 'loader-circle' : 'trash-2'"
                class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full"
                :class="deletingId === doc.id ? 'animate-spin' : ''"
              ></span>
            </button>
          </li>
        </ul>
      </section>
    </div>
  </div>
</template>
