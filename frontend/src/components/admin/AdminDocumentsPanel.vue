<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'

import {
  clearDocuments,
  createKnowledgeBase,
  deleteDocument,
  deleteKnowledgeBase,
  listChunkStrategies,
  listDocuments,
  listKnowledgeBases,
  updateKnowledgeBase,
  uploadDocument,
  type ChunkStrategyInfo,
} from '@/api/admin'
import type { DocumentMeta, KnowledgeBase } from '@/api/rag'
import ConfirmDialog from '@/components/ConfirmDialog.vue'
import { useDocumentsStore } from '@/stores/documents'

const documentsStore = useDocumentsStore()

const knowledgeBases = ref<KnowledgeBase[]>([])
const selectedKbId = ref('')
const loadingKbs = ref(false)
const newKbName = ref('')
const creatingKb = ref(false)

/** 分块策略选项与全局默认策略（知识库未配置时生效） */
const chunkStrategies = ref<ChunkStrategyInfo[]>([])
const globalChunkStrategy = ref('fixed')
/** 新建知识库时选择的策略，空串表示跟随全局 */
const newKbStrategy = ref('')

const documents = ref<DocumentMeta[]>([])
const loading = ref(false)
const uploading = ref(false)
const uploadName = ref('')
const deletingId = ref('')
const dragging = ref(false)
const notice = ref<{ ok: boolean; text: string } | null>(null)
const fileInput = ref<HTMLInputElement | null>(null)

const totalChunks = ref(0)

/** 自定义确认框（替代原生 confirm）：askConfirm 挂起 Promise，等用户点按钮后 resolve */
const confirmDialog = ref<{ title: string; description: string; confirmText: string } | null>(null)
let confirmResolver: ((ok: boolean) => void) | null = null

function askConfirm(options: { title: string; description: string; confirmText?: string }) {
  confirmDialog.value = {
    title: options.title,
    description: options.description,
    confirmText: options.confirmText ?? '删除',
  }
  return new Promise<boolean>((resolve) => {
    confirmResolver = resolve
  })
}

function settleConfirm(ok: boolean) {
  confirmDialog.value = null
  const resolve = confirmResolver
  confirmResolver = null
  resolve?.(ok)
}

const selectedKb = computed(
  () => knowledgeBases.value.find((kb) => kb.id === selectedKbId.value) ?? null,
)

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

/** 刷新知识库列表 + 当前库的文档；同时同步侧边栏统计 */
async function loadAll() {
  loadingKbs.value = true
  try {
    knowledgeBases.value = await listKnowledgeBases()
    if (!knowledgeBases.value.some((kb) => kb.id === selectedKbId.value)) {
      selectedKbId.value = knowledgeBases.value[0]?.id ?? ''
    }
    await loadDocuments()
    await documentsStore.load()
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '加载失败' }
  } finally {
    loadingKbs.value = false
  }
}

/** 分块策略下拉数据（失败不影响页面其它功能） */
async function loadStrategies() {
  try {
    const options = await listChunkStrategies()
    chunkStrategies.value = options.strategies ?? []
    globalChunkStrategy.value = options.global || 'fixed'
  } catch {
    chunkStrategies.value = []
  }
}

/** 显示用的策略名：空串表示跟随全局 */
function strategyLabel(code: string) {
  if (!code) return `跟随全局（${globalChunkStrategy.value}）`
  return chunkStrategies.value.find((item) => item.code === code)?.label ?? code
}

async function loadDocuments() {
  if (!selectedKbId.value) {
    documents.value = []
    totalChunks.value = 0
    return
  }
  loading.value = true
  try {
    documents.value = await listDocuments(selectedKbId.value)
    totalChunks.value = documents.value.reduce((sum, doc) => sum + (doc.chunkCount || 0), 0)
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '加载失败' }
  } finally {
    loading.value = false
  }
}

async function selectKb(kb: KnowledgeBase) {
  if (uploading.value || kb.id === selectedKbId.value) return
  selectedKbId.value = kb.id
  notice.value = null
  await loadDocuments()
}

async function createKb() {
  const name = newKbName.value.trim()
  if (!name || creatingKb.value) return
  creatingKb.value = true
  notice.value = null
  try {
    const created = await createKnowledgeBase({
      name,
      chunkStrategy: newKbStrategy.value || undefined,
    })
    newKbName.value = ''
    selectedKbId.value = created.id
    notice.value = { ok: true, text: `知识库「${created.name}」已创建` }
    await loadAll()
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '创建失败' }
  } finally {
    creatingKb.value = false
  }
}

async function renameKb(kb: KnowledgeBase) {
  const name = prompt('新的知识库名称', kb.name)
  if (name === null) return
  const trimmed = name.trim()
  if (!trimmed || trimmed === kb.name) return
  try {
    await updateKnowledgeBase(kb.id, { name: trimmed, description: kb.description })
    notice.value = { ok: true, text: '已重命名' }
    await loadAll()
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '重命名失败' }
  }
}

async function removeKb(kb: KnowledgeBase) {
  if (knowledgeBases.value.length <= 1) {
    notice.value = { ok: false, text: '至少保留一个知识库' }
    return
  }
  const confirmed = await askConfirm({
    title: `确定删除知识库「${kb.name}」？`,
    description: `该库的 Milvus 集合会被直接删除（dropCollection），${kb.docCount} 篇文档将永久丢失，且不可恢复。`,
    confirmText: '删除知识库',
  })
  if (!confirmed) return
  try {
    await deleteKnowledgeBase(kb.id)
    if (selectedKbId.value === kb.id) selectedKbId.value = ''
    notice.value = { ok: true, text: `知识库「${kb.name}」已删除` }
    await loadAll()
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '删除失败' }
  }
}

/** 切换分块策略：只影响之后上传的文档，已入库分块不会重算 */
async function changeKbStrategy(kb: KnowledgeBase, event: Event) {
  const code = (event.target as HTMLSelectElement).value
  if (code === kb.chunkStrategy) return
  try {
    await updateKnowledgeBase(kb.id, {
      name: kb.name,
      description: kb.description,
      chunkStrategy: code,
    })
    notice.value = { ok: true, text: `「${kb.name}」分块策略已切换为 ${strategyLabel(code)}，重新上传文档后生效` }
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '切换分块策略失败' }
  } finally {
    await loadAll()
  }
}

async function upload(file: File) {
  if (uploading.value) return
  if (!selectedKbId.value) {
    notice.value = { ok: false, text: '请先选择或新建一个知识库' }
    return
  }
  if (!file.name.toLowerCase().endsWith('.pdf')) {
    notice.value = { ok: false, text: '仅支持 PDF 文件' }
    return
  }

  uploading.value = true
  uploadName.value = file.name
  notice.value = null

  try {
    const data = await uploadDocument(selectedKbId.value, file)
    notice.value = {
      ok: true,
      text: `《${data.fileName}》已入库，共 ${data.chunkCount} 个分块`,
    }
    await loadAll()
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '上传失败' }
  } finally {
    uploading.value = false
    uploadName.value = ''
  }
}

async function removeDocument(doc: DocumentMeta) {
  const confirmed = await askConfirm({
    title: `确定删除《${doc.fileName}》？`,
    description: `该文档的 ${doc.chunkCount} 个分块会从知识库中移除，且不可恢复。`,
    confirmText: '删除文档',
  })
  if (!confirmed) return
  deletingId.value = doc.id
  try {
    await deleteDocument(doc.kbId, doc.id)
    notice.value = { ok: true, text: `已删除《${doc.fileName}》` }
    await loadAll()
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '删除失败' }
  } finally {
    deletingId.value = ''
  }
}

async function clearKnowledgeBase() {
  if (!documents.value.length || !selectedKb.value) return
  const confirmed = await askConfirm({
    title: `确定清空知识库「${selectedKb.value.name}」？`,
    description: `本库 ${documents.value.length} 篇文档会从 Milvus 中全部删除，且不可恢复。`,
    confirmText: '清空本库',
  })
  if (!confirmed) return
  try {
    await clearDocuments(selectedKb.value.id)
    notice.value = { ok: true, text: '知识库已清空' }
    await loadAll()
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

onMounted(() => {
  loadStrategies()
  loadAll()
})
</script>

<template>
  <div class="space-y-6">
    <!-- 知识库管理 -->
    <section class="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
      <div class="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h2 class="text-base font-semibold text-slate-800">知识库</h2>
          <p class="mt-1 text-xs text-slate-400">
            一个知识库对应 Milvus 中的一个集合，向量维度与模型在建库时确定，之后不可修改
          </p>
        </div>
        <span class="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs text-slate-500">
          {{ knowledgeBases.length }} 个
        </span>
      </div>

      <div v-if="loadingKbs" class="mt-4 flex items-center gap-2 text-sm text-slate-400">
        <span
          v-icon="'loader-circle'"
          class="inline-flex h-4 w-4 animate-spin [&>svg]:h-full [&>svg]:w-full"
        ></span>
        加载中…
      </div>

      <ul v-else class="mt-4 flex flex-wrap gap-2">
        <li v-for="kb in knowledgeBases" :key="kb.id">
          <div
            class="flex items-center gap-1 rounded-xl border px-3 py-2 transition"
            :class="
              kb.id === selectedKbId
                ? 'border-primary-300 bg-primary-50 text-primary-700'
                : 'border-slate-200 bg-white text-slate-600 hover:border-primary-200'
            "
          >
            <button type="button" class="max-w-40 truncate text-sm" @click="selectKb(kb)">
              {{ kb.name }}
              <span class="ml-1 text-[11px] text-slate-400">{{ kb.docCount }}</span>
            </button>
            <button
              type="button"
              class="ml-1 flex h-6 w-6 items-center justify-center rounded text-slate-300 transition hover:bg-white hover:text-primary-600"
              title="重命名"
              @click="renameKb(kb)"
            >
              <span v-icon="'pencil'" class="inline-flex h-3 w-3 [&>svg]:h-full [&>svg]:w-full"></span>
            </button>
            <button
              type="button"
              class="flex h-6 w-6 items-center justify-center rounded text-slate-300 transition hover:bg-white hover:text-rose-600 disabled:cursor-not-allowed disabled:opacity-40"
              title="删除知识库"
              :disabled="knowledgeBases.length <= 1"
              @click="removeKb(kb)"
            >
              <span v-icon="'trash-2'" class="inline-flex h-3 w-3 [&>svg]:h-full [&>svg]:w-full"></span>
            </button>
          </div>
        </li>
      </ul>

      <div class="mt-4 flex flex-wrap items-center gap-2">
        <input
          v-model="newKbName"
          type="text"
          maxlength="64"
          placeholder="新知识库名称，如：产品手册"
          class="min-w-0 flex-1 rounded-xl border border-slate-200 bg-slate-50 px-3.5 py-2 text-sm text-slate-700 outline-none transition placeholder:text-slate-400 focus:border-primary-400 focus:bg-white focus:ring-4 focus:ring-primary-500/15"
          @keydown.enter="createKb"
        />
        <select
          v-model="newKbStrategy"
          class="rounded-xl border border-slate-200 bg-white px-3 py-2 text-xs text-slate-600 outline-none transition focus:border-primary-400 focus:ring-4 focus:ring-primary-500/15"
          title="分块策略：决定上传文档如何切块；留空表示跟随全局配置"
        >
          <option value="">跟随全局（{{ globalChunkStrategy }}）</option>
          <option v-for="item in chunkStrategies" :key="item.code" :value="item.code">
            {{ item.label }}
          </option>
        </select>
        <button
          type="button"
          :disabled="!newKbName.trim() || creatingKb"
          class="flex items-center gap-1.5 rounded-xl bg-primary-500 px-4 py-2 text-xs font-semibold text-white shadow-sm transition hover:brightness-110 disabled:cursor-not-allowed disabled:opacity-40"
          @click="createKb"
        >
          <span v-icon="'plus'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
          新建
        </button>
      </div>

      <p v-if="selectedKb" class="mt-3 text-[11px] text-slate-400">
        当前知识库：{{ selectedKb.name }} · 集合 {{ selectedKb.collectionName }} ·
        模型 {{ selectedKb.embeddingModel }} · {{ selectedKb.vectorDim }} 维
      </p>

      <div
        v-if="selectedKb"
        class="mt-2 flex flex-wrap items-center gap-2 text-[11px] text-slate-400"
      >
        <span>分块策略</span>
        <select
          :value="selectedKb.chunkStrategy"
          class="rounded-lg border border-slate-200 bg-white px-2 py-1 text-[11px] text-slate-600 outline-none transition focus:border-primary-400"
          @change="changeKbStrategy(selectedKb, $event)"
        >
          <option value="">跟随全局（{{ globalChunkStrategy }}）</option>
          <option v-for="item in chunkStrategies" :key="item.code" :value="item.code">
            {{ item.label }}
          </option>
        </select>
        <span class="text-slate-300">仅对之后上传的文档生效，已入库文档需重新上传</span>
      </div>
    </section>

    <!-- 上传文档 -->
    <section class="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
      <h2 class="text-base font-semibold text-slate-800">上传文档</h2>
      <p class="mt-1 text-xs text-slate-400">
        上传 PDF 后会自动解析、分块、向量化并写入
        {{ selectedKb ? `「${selectedKb.name}」` : '所选知识库' }}；同一知识库内同名文件会覆盖旧版本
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
          !selectedKbId
            ? 'cursor-not-allowed border-slate-200 bg-slate-50 opacity-60'
            : dragging
              ? 'border-primary-400 bg-primary-50'
              : 'border-slate-200 bg-slate-50 hover:border-primary-300 hover:bg-primary-50/40'
        "
        @click="selectedKbId && !uploading && pickFile()"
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

    <section class="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
      <header
        class="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 px-6 py-4"
      >
        <div class="flex items-center gap-2">
          <h2 class="text-base font-semibold text-slate-800">已入库文档</h2>
          <span class="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs text-slate-500">
            {{ documents.length }} 篇 · {{ totalChunks }} 分块
          </span>
        </div>
        <div class="flex items-center gap-2">
          <button
            type="button"
            :disabled="loading || uploading || !selectedKbId"
            class="flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3.5 py-2 text-xs font-medium text-slate-600 transition hover:border-primary-300 hover:text-primary-700 disabled:opacity-50"
            @click="loadAll"
          >
            <span v-icon="'refresh-cw'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
            刷新
          </button>
          <button
            type="button"
            :disabled="!documents.length || uploading"
            class="flex items-center gap-1.5 rounded-lg border border-rose-200 bg-white px-3.5 py-2 text-xs font-medium text-rose-600 transition hover:bg-rose-50 disabled:cursor-not-allowed disabled:opacity-40"
            @click="clearKnowledgeBase"
          >
            <span v-icon="'trash-2'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
            清空本库
          </button>
        </div>
      </header>

      <div
        v-if="loading"
        class="flex items-center justify-center gap-2 px-6 py-12 text-sm text-slate-400"
      >
        <span
          v-icon="'loader-circle'"
          class="inline-flex h-4 w-4 animate-spin [&>svg]:h-full [&>svg]:w-full"
        ></span>
        加载中…
      </div>

      <div v-else-if="!documents.length" class="flex flex-col items-center px-6 py-14 text-center">
        <span v-icon="'inbox'" class="inline-flex h-10 w-10 text-slate-300 [&>svg]:h-full [&>svg]:w-full"></span>
        <p class="mt-3 text-sm font-medium text-slate-500">这个知识库还是空的</p>
        <p class="mt-1 text-xs text-slate-400">上传一个 PDF 就能开始问答了</p>
      </div>

      <ul v-else class="divide-y divide-slate-100">
        <li
          v-for="doc in documents"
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

    <ConfirmDialog
      :open="confirmDialog !== null"
      :title="confirmDialog?.title ?? ''"
      :description="confirmDialog?.description ?? ''"
      :confirm-text="confirmDialog?.confirmText ?? '删除'"
      @confirm="settleConfirm(true)"
      @cancel="settleConfirm(false)"
    />
  </div>
</template>
