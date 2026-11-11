<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue'

import { createRole, deleteRole, listRoles, updateRole, type RoleInfo } from '@/api/admin'

const roles = ref<RoleInfo[]>([])
const loading = ref(false)
const submitting = ref(false)
const busyId = ref('')
const notice = ref<{ ok: boolean; text: string } | null>(null)

const form = reactive({ code: '', name: '', description: '' })

const editingId = ref('')
const editingName = ref('')
const editingDescription = ref('')

async function load() {
  loading.value = true
  try {
    roles.value = await listRoles()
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
    const created = await createRole({
      code: form.code,
      name: form.name,
      description: form.description,
    })
    roles.value = [...roles.value, created]
    notice.value = { ok: true, text: `角色 ${created.code} 已创建` }
    form.code = ''
    form.name = ''
    form.description = ''
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '创建失败' }
  } finally {
    submitting.value = false
  }
}

function startEdit(role: RoleInfo) {
  editingId.value = role.id
  editingName.value = role.name
  editingDescription.value = role.description
}

async function saveEdit(role: RoleInfo) {
  busyId.value = role.id
  try {
    const updated = await updateRole(role.id, {
      name: editingName.value,
      description: editingDescription.value,
    })
    roles.value = roles.value.map((item) => (item.id === updated.id ? updated : item))
    notice.value = { ok: true, text: `角色 ${updated.code} 已更新` }
    editingId.value = ''
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '保存失败' }
  } finally {
    busyId.value = ''
  }
}

async function remove(role: RoleInfo) {
  if (!confirm(`确定删除角色《${role.name}》？`)) return
  busyId.value = role.id
  try {
    await deleteRole(role.id)
    roles.value = roles.value.filter((item) => item.id !== role.id)
    notice.value = { ok: true, text: `角色 ${role.code} 已删除` }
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
      <h2 class="text-base font-semibold text-slate-800">新建角色</h2>
      <p class="mt-1 text-xs text-slate-400">
        编码用于权限判断，全大写且创建后不可修改；ADMIN 是后台管理员的判定依据
      </p>

      <form class="mt-4 grid gap-3 sm:grid-cols-3" @submit.prevent="submit">
        <input
          v-model="form.code"
          required
          placeholder="编码，如 EDITOR"
          class="rounded-xl border border-slate-200 px-3.5 py-2 text-sm outline-none transition focus:border-primary-400 focus:ring-2 focus:ring-primary-100"
        />
        <input
          v-model="form.name"
          required
          placeholder="名称，如 内容编辑"
          class="rounded-xl border border-slate-200 px-3.5 py-2 text-sm outline-none transition focus:border-primary-400 focus:ring-2 focus:ring-primary-100"
        />
        <input
          v-model="form.description"
          placeholder="说明（可选）"
          class="rounded-xl border border-slate-200 px-3.5 py-2 text-sm outline-none transition focus:border-primary-400 focus:ring-2 focus:ring-primary-100"
        />
        <div class="sm:col-span-3">
          <button
            type="submit"
            :disabled="submitting"
            class="rounded-xl bg-primary-500 px-4 py-2 text-sm font-semibold text-white transition hover:bg-primary-600 disabled:opacity-50"
          >
            {{ submitting ? '创建中…' : '创建角色' }}
          </button>
        </div>
      </form>
    </section>

    <section class="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
      <header class="flex items-center justify-between border-b border-slate-100 px-6 py-4">
        <div class="flex items-center gap-2">
          <h2 class="text-base font-semibold text-slate-800">角色列表</h2>
          <span class="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs text-slate-500">
            {{ roles.length }} 个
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

      <ul v-else class="divide-y divide-slate-100">
        <li v-for="role in roles" :key="role.id" class="px-4 py-4 sm:px-6">
          <div class="flex flex-wrap items-start gap-3">
            <span
              class="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl"
              :class="
                role.code === 'ADMIN' ? 'bg-amber-50 text-amber-600' : 'bg-primary-50 text-primary-600'
              "
            >
              <span v-icon="'shield'" class="inline-flex h-4 w-4 [&>svg]:h-full [&>svg]:w-full"></span>
            </span>

            <div class="min-w-0 flex-1">
              <template v-if="editingId === role.id">
                <input
                  v-model="editingName"
                  class="w-full rounded-lg border border-slate-200 px-2.5 py-1.5 text-sm outline-none focus:border-primary-400"
                />
                <input
                  v-model="editingDescription"
                  placeholder="说明"
                  class="mt-2 w-full rounded-lg border border-slate-200 px-2.5 py-1.5 text-xs outline-none focus:border-primary-400"
                />
              </template>
              <template v-else>
                <p class="flex flex-wrap items-center gap-2 text-sm font-medium text-slate-700">
                  {{ role.name }}
                  <span class="rounded bg-slate-100 px-1.5 py-0.5 text-[11px] text-slate-500">
                    {{ role.code }}
                  </span>
                  <span
                    v-if="role.builtIn"
                    class="rounded-full bg-slate-100 px-2 py-0.5 text-[10px] text-slate-500"
                  >
                    内置
                  </span>
                </p>
                <p class="mt-0.5 text-xs text-slate-400">
                  {{ role.description || '暂无说明' }} · {{ role.userCount }} 个用户
                </p>
              </template>
            </div>

            <div class="flex items-center gap-2">
              <template v-if="editingId === role.id">
                <button
                  type="button"
                  :disabled="busyId === role.id"
                  class="rounded-lg bg-primary-500 px-3 py-1.5 text-xs font-semibold text-white transition hover:bg-primary-600 disabled:opacity-50"
                  @click="saveEdit(role)"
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
                  class="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-600 transition hover:border-primary-300 hover:text-primary-700"
                  @click="startEdit(role)"
                >
                  编辑
                </button>
                <button
                  type="button"
                  :disabled="role.builtIn || busyId === role.id"
                  class="rounded-lg border border-rose-200 bg-white px-3 py-1.5 text-xs font-medium text-rose-600 transition hover:bg-rose-50 disabled:cursor-not-allowed disabled:opacity-40"
                  @click="remove(role)"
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
