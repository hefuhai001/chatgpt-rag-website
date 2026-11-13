<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'

/**
 * 自定义确认框：替代浏览器原生 confirm()，样式与站点一致。
 * 用法：<ConfirmDialog :open="..." title="..." description="..." @confirm="..." @cancel="..." />
 */
const props = withDefaults(
  defineProps<{
    open: boolean
    title: string
    description?: string
    confirmText?: string
    cancelText?: string
    /** 危险操作（删除等）用红色确认按钮 */
    danger?: boolean
    /** 处理中：禁用按钮并显示转圈 */
    loading?: boolean
  }>(),
  {
    description: '',
    confirmText: '确认',
    cancelText: '取消',
    danger: true,
    loading: false,
  },
)

const emit = defineEmits<{ confirm: []; cancel: [] }>()

const cancelEl = ref<HTMLButtonElement | null>(null)

function close() {
  if (props.loading) return
  emit('cancel')
}

function onKeydown(event: KeyboardEvent) {
  if (!props.open) return
  if (event.key === 'Escape') {
    event.preventDefault()
    close()
  }
}

watch(
  () => props.open,
  async (open) => {
    if (!open) return
    // 打开时把焦点放到"取消"上，避免误触删除
    await nextTick()
    cancelEl.value?.focus()
  },
)

onMounted(() => document.addEventListener('keydown', onKeydown))
onBeforeUnmount(() => document.removeEventListener('keydown', onKeydown))
</script>

<template>
  <Teleport to="body">
    <div
      v-if="open"
      class="fixed inset-0 z-50 flex items-center justify-center px-4 py-8"
      role="dialog"
      aria-modal="true"
    >
      <div class="absolute inset-0 bg-slate-900/40 backdrop-blur-sm" @click="close"></div>

      <div
        class="relative w-full max-w-md animate-fade-up rounded-2xl bg-white p-6 shadow-xl ring-1 ring-slate-200"
      >
        <div class="flex items-start gap-3">
          <span
            class="flex h-10 w-10 shrink-0 items-center justify-center rounded-full"
            :class="danger ? 'bg-rose-50 text-rose-600' : 'bg-primary-50 text-primary-600'"
          >
            <span
              v-icon="danger ? 'alert-triangle' : 'info'"
              class="inline-flex h-5 w-5 [&>svg]:h-full [&>svg]:w-full"
            ></span>
          </span>
          <div class="min-w-0 flex-1">
            <h3 class="text-base font-semibold break-words text-slate-800">{{ title }}</h3>
            <p
              v-if="description"
              class="mt-1.5 text-sm leading-relaxed break-words whitespace-pre-line text-slate-500"
            >
              {{ description }}
            </p>
          </div>
        </div>

        <div class="mt-6 flex justify-end gap-2">
          <button
            ref="cancelEl"
            type="button"
            :disabled="loading"
            class="rounded-xl border border-slate-200 bg-white px-4 py-2 text-sm font-medium text-slate-600 transition hover:bg-slate-50 disabled:opacity-50"
            @click="close"
          >
            {{ cancelText }}
          </button>
          <button
            type="button"
            :disabled="loading"
            class="flex items-center gap-1.5 rounded-xl px-4 py-2 text-sm font-semibold text-white shadow-sm transition disabled:opacity-60"
            :class="
              danger ? 'bg-rose-600 hover:bg-rose-700' : 'bg-primary-500 hover:bg-primary-600'
            "
            @click="emit('confirm')"
          >
            <span
              v-if="loading"
              v-icon="'loader-circle'"
              class="inline-flex h-3.5 w-3.5 animate-spin [&>svg]:h-full [&>svg]:w-full"
            ></span>
            {{ loading ? '处理中…' : confirmText }}
          </button>
        </div>
      </div>
    </div>
  </Teleport>
</template>
