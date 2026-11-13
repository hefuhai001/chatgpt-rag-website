<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'

import {
  createSuggestedQuestion,
  deleteSuggestedQuestion,
  listSuggestedQuestions,
  updateSuggestedQuestion,
} from '@/api/admin'
import type { SuggestedQuestion } from '@/api/rag'

const questions = ref<SuggestedQuestion[]>([])
const loading = ref(false)
const submitting = ref(false)
const busyId = ref('')
const notice = ref<{ ok: boolean; text: string } | null>(null)

const form = reactive({ label: '', question: '', icon: '', sortOrder: '' })

const editingId = ref('')
const editing = reactive({ label: '', question: '', icon: '', sortOrder: 0 })

async function load() {
  loading.value = true
  try {
    questions.value = await listSuggestedQuestions()
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '加载失败' }
  } finally {
    loading.value = false
  }
}

async function submit() {
  submitting.value = true
  notice.value = null
  try {
    const created = await createSuggestedQuestion({
      label: form.label,
      question: form.question,
      icon: form.icon || undefined,
      sortOrder: form.sortOrder.trim() ? Number(form.sortOrder) : undefined,
    })
    questions.value = [...questions.value, created].sort(
      (a, b) => a.sortOrder - b.sortOrder || a.createdAt.localeCompare(b.createdAt),
    )
    notice.value = { ok: true, text: `推荐问题《${created.label}》已创建` }
    form.label = ''
    form.question = ''
    form.icon = ''
    form.sortOrder = ''
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '创建失败' }
  } finally {
    submitting.value = false
  }
}

function startEdit(question: SuggestedQuestion) {
  editingId.value = question.id
  editing.label = question.label
  editing.question = question.question
  editing.icon = question.icon
  editing.sortOrder = question.sortOrder
}

async function saveEdit(question: SuggestedQuestion) {
  busyId.value = question.id
  try {
    const updated = await updateSuggestedQuestion(question.id, {
      label: editing.label,
      question: editing.question,
      icon: editing.icon,
      sortOrder: editing.sortOrder,
    })
    questions.value = questions.value.map((item) => (item.id === updated.id ? updated : item))
    notice.value = { ok: true, text: `推荐问题《${updated.label}》已更新` }
    editingId.value = ''
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '保存失败' }
  } finally {
    busyId.value = ''
  }
}

async function toggleEnabled(question: SuggestedQuestion) {
  busyId.value = question.id
  try {
    const updated = await updateSuggestedQuestion(question.id, { enabled: !question.enabled })
    questions.value = questions.value.map((item) => (item.id === updated.id ? updated : item))
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '操作失败' }
  } finally {
    busyId.value = ''
  }
}

async function remove(question: SuggestedQuestion) {
  if (!confirm(`确定删除推荐问题《${question.label}》？`)) return
  busyId.value = question.id
  try {
    await deleteSuggestedQuestion(question.id)
    questions.value = questions.value.filter((item) => item.id !== question.id)
    notice.value = { ok: true, text: `推荐问题《${question.label}》已删除` }
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '删除失败' }
  } finally {
    busyId.value = ''
  }
}

onMounted(load)
</script>

<template>
  <div class="space-y-5">
    <div
      v-if="notice"
      class="flex items-start gap-2 rounded-xl px-4 py-3 text-sm"
      :class="notice.ok ? 'bg-primary-50 text-primary-700' : 'bg-rose-50 text-rose-600'"
    >
      <span
        v-icon="notice.ok ? 'circle-check' : 'alert-triangle'"
        class="mt-0.5 inline-flex h-4 w-4 shrink-0 [&>svg]:h-full [&>svg]:w-full"
      ></span>
      <span class="min-w-0 break-words">{{ notice.text }}</span>
    </div>

    <section class="rounded-2xl border border-slate-200 bg-white p-6 shadow-sm">
      <h2 class="text-base font-semibold text-slate-800">新建推荐问题</h2>
      <p class="mt-1 text-xs text-slate-400">
        展示在前台问答页的"试试问"里；排序值越小越靠前，留空则追加到末尾
      </p>

      <form class="mt-4 grid gap-3 sm:grid-cols-2" @submit.prevent="submit">
        <input
          v-model="form.label"
          required
          placeholder="展示文本，如 产品保修期"
          class="rounded-xl border border-slate-200 px-3.5 py-2 text-sm outline-none transition focus:border-primary-400 focus:ring-2 focus:ring-primary-100"
        />
        <input
          v-model="form.icon"
          placeholder="图标名，如 shield-check（可选）"
          class="rounded-xl border border-slate-200 px-3.5 py-2 text-sm outline-none transition focus:border-primary-400 focus:ring-2 focus:ring-primary-100"
        />
        <input
          v-model="form.question"
          required
          placeholder="点击后发送的问题，如 产品保修期是多久？"
          class="rounded-xl border border-slate-200 px-3.5 py-2 text-sm outline-none transition focus:border-primary-400 focus:ring-2 focus:ring-primary-100 sm:col-span-2"
        />
        <input
          v-model="form.sortOrder"
          type="number"
          placeholder="排序值（可选，默认追加到末尾）"
          class="rounded-xl border border-slate-200 px-3.5 py-2 text-sm outline-none transition focus:border-primary-400 focus:ring-2 focus:ring-primary-100"
        />
        <div class="flex items-center sm:justify-end">
          <button
            type="submit"
            :disabled="submitting"
            class="rounded-xl bg-primary-500 px-4 py-2 text-sm font-semibold text-white transition hover:bg-primary-600 disabled:opacity-50"
          >
            {{ submitting ? '创建中…' : '创建推荐问题' }}
          </button>
        </div>
      </form>
    </section>

    <section class="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
      <header class="flex items-center justify-between border-b border-slate-100 px-6 py-4">
        <div class="flex items-center gap-2">
          <h2 class="text-base font-semibold text-slate-800">推荐问题列表</h2>
          <span class="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs text-slate-500">
            {{ questions.length }} 条
          </span>
        </div>
        <button
          type="button"
          :disabled="loading"
          class="flex items-center gap-1.5 rounded-lg border border-slate-200 bg-white px-3.5 py-2 text-xs font-medium text-slate-600 transition hover:border-primary-300 hover:text-primary-700 disabled:opacity-50"
          @click="load"
        >
          <span v-icon="'refresh-cw'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
          刷新
        </button>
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

      <p v-else-if="questions.length === 0" class="px-6 py-12 text-center text-sm text-slate-400">
        还没有推荐问题，先在上方创建一条
      </p>

      <ul v-else class="divide-y divide-slate-100">
        <li v-for="question in questions" :key="question.id" class="px-4 py-4 sm:px-6">
          <div class="flex flex-wrap items-start gap-3">
            <span
              class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl"
              :class="
                question.enabled ? 'bg-primary-50 text-primary-600' : 'bg-slate-100 text-slate-400'
              "
            >
              <span
                v-icon="question.icon || 'help-circle'"
                class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full"
              ></span>
            </span>

            <div class="min-w-0 flex-1">
              <template v-if="editingId === question.id">
                <div class="grid gap-2 sm:grid-cols-2">
                  <input
                    v-model="editing.label"
                    class="w-full rounded-lg border border-slate-200 px-2.5 py-1.5 text-sm outline-none focus:border-primary-400"
                  />
                  <input
                    v-model="editing.icon"
                    placeholder="图标名"
                    class="w-full rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs outline-none focus:border-primary-400"
                  />
                  <input
                    v-model="editing.question"
                    class="w-full rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs outline-none focus:border-primary-400 sm:col-span-2"
                  />
                  <input
                    v-model.number="editing.sortOrder"
                    type="number"
                    placeholder="排序值"
                    class="w-full rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs outline-none focus:border-primary-400"
                  />
                </div>
              </template>
              <template v-else>
                <p class="flex flex-wrap items-center gap-2 text-sm font-medium text-slate-700">
                  {{ question.label }}
                  <span class="rounded bg-slate-100 px-1.5 py-0.5 text-[11px] text-slate-500">
                    排序 {{ question.sortOrder }}
                  </span>
                  <span
                    v-if="!question.enabled"
                    class="rounded-full bg-slate-100 px-2 py-0.5 text-[10px] text-slate-500"
                  >
                    已隐藏
                  </span>
                </p>
                <p class="mt-0.5 break-words text-xs text-slate-400">{{ question.question }}</p>
              </template>
            </div>

            <div class="flex items-center gap-2">
              <template v-if="editingId === question.id">
                <button
                  type="button"
                  :disabled="busyId === question.id"
                  class="rounded-lg bg-primary-500 px-3 py-1.5 text-xs font-semibold text-white transition hover:bg-primary-600 disabled:opacity-50"
                  @click="saveEdit(question)"
                >
                  保存
                </button>
                <button
                  type="button"
                  class="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs text-slate-600 transition hover:bg-slate-50"
                  @click="editingId = ''"
                >
                  取消
                </button>
              </template>
              <template v-else>
                <button
                  type="button"
                  :disabled="busyId === question.id"
                  class="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-600 transition hover:border-primary-300 hover:text-primary-700 disabled:opacity-50"
                  @click="toggleEnabled(question)"
                >
                  {{ question.enabled ? '隐藏' : '展示' }}
                </button>
                <button
                  type="button"
                  class="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-600 transition hover:border-primary-300 hover:text-primary-700"
                  @click="startEdit(question)"
                >
                  编辑
                </button>
                <button
                  type="button"
                  :disabled="busyId === question.id"
                  class="rounded-lg border border-rose-200 bg-white px-3 py-1.5 text-xs font-medium text-rose-600 transition hover:bg-rose-50 disabled:opacity-40"
                  @click="remove(question)"
                >
                  删除
                </button>
              </template>
            </div>
          </div>
        </li>
      </ul>
    </section>
  </div>
</template>
