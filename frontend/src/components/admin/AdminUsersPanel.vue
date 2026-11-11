<script setup lang="ts">
import { onMounted, ref } from 'vue'

import {
  assignUserRoles,
  listRoles,
  listUsers,
  setUserEnabled,
  type AdminUser,
  type RoleInfo,
} from '@/api/admin'

const users = ref<AdminUser[]>([])
const roles = ref<RoleInfo[]>([])
const loading = ref(false)
const busyId = ref('')
const notice = ref<{ ok: boolean; text: string } | null>(null)

const editing = ref<AdminUser | null>(null)
const editingRoles = ref<string[]>([])
const saving = ref(false)

async function load() {
  loading.value = true
  try {
    const [userList, roleList] = await Promise.all([listUsers(), listRoles()])
    users.value = userList
    roles.value = roleList
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '加载失败' }
  } finally {
    loading.value = false
  }
}

async function toggleEnabled(user: AdminUser) {
  busyId.value = user.id
  notice.value = null
  try {
    const updated = await setUserEnabled(user.id, !user.enabled)
    users.value = users.value.map((item) => (item.id === updated.id ? updated : item))
    notice.value = { ok: true, text: `${user.username} 已${updated.enabled ? '启用' : '禁用'}` }
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '操作失败' }
  } finally {
    busyId.value = ''
  }
}

function openRoles(user: AdminUser) {
  editing.value = user
  editingRoles.value = [...user.roles]
}

function toggleRole(code: string) {
  editingRoles.value = editingRoles.value.includes(code)
    ? editingRoles.value.filter((item) => item !== code)
    : [...editingRoles.value, code]
}

async function saveRoles() {
  if (!editing.value) return
  if (!editingRoles.value.length) {
    notice.value = { ok: false, text: '请至少选择一个角色' }
    return
  }
  saving.value = true
  try {
    const updated = await assignUserRoles(editing.value.id, editingRoles.value)
    users.value = users.value.map((item) => (item.id === updated.id ? updated : item))
    notice.value = { ok: true, text: `${updated.username} 的角色已更新` }
    editing.value = null
  } catch (e) {
    notice.value = { ok: false, text: e instanceof Error ? e.message : '保存失败' }
  } finally {
    saving.value = false
  }
}

function formatTime(iso: string) {
  if (!iso) return '-'
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return iso
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

onMounted(load)
</script>

<template>
  <div class="space-y-4">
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

    <section class="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-sm">
      <header
        class="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 px-6 py-4"
      >
        <div class="flex items-center gap-2">
          <h2 class="text-base font-semibold text-slate-800">用户</h2>
          <span class="rounded-full bg-slate-100 px-2.5 py-0.5 text-xs text-slate-500">
            {{ users.length }} 人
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

      <div v-if="loading" class="flex items-center justify-center gap-2 px-6 py-12 text-sm text-slate-400">
        <span
          v-icon="'loader-circle'"
          class="inline-flex h-4 w-4 animate-spin [&>svg]:h-full [&>svg]:w-full"
        ></span>
        加载中…
      </div>

      <ul v-else class="divide-y divide-slate-100">
        <li
          v-for="user in users"
          :key="user.id"
          class="flex flex-wrap items-center gap-3 px-4 py-4 sm:px-6"
        >
          <span
            class="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-primary-50 text-xs font-semibold text-primary-600"
          >
            {{ (user.nickname || user.username).slice(0, 1).toUpperCase() }}
          </span>

          <div class="min-w-0 flex-1">
            <p class="flex items-center gap-2 truncate text-sm font-medium text-slate-700">
              {{ user.nickname || user.username }}
              <span
                v-if="!user.enabled"
                class="rounded-full bg-rose-50 px-2 py-0.5 text-[10px] text-rose-600"
              >
                已禁用
              </span>
            </p>
            <p class="mt-0.5 truncate text-xs text-slate-400">
              @{{ user.username }} · 注册于 {{ formatTime(user.createdAt) }}
            </p>
          </div>

          <div class="flex flex-wrap items-center gap-1.5">
            <span
              v-for="code in user.roles"
              :key="code"
              class="rounded-full px-2 py-0.5 text-[11px]"
              :class="
                code === 'ADMIN'
                  ? 'bg-amber-50 text-amber-700'
                  : 'bg-slate-100 text-slate-600'
              "
            >
              {{ code }}
            </span>
            <span v-if="!user.roles.length" class="text-[11px] text-slate-400">无角色</span>
          </div>

          <div class="flex items-center gap-2">
            <button
              type="button"
              :disabled="busyId === user.id"
              class="rounded-lg border border-slate-200 bg-white px-3 py-1.5 text-xs font-medium text-slate-600 transition hover:border-primary-300 hover:text-primary-700 disabled:opacity-50"
              @click="openRoles(user)"
            >
              分配角色
            </button>
            <button
              type="button"
              :disabled="busyId === user.id"
              class="rounded-lg border px-3 py-1.5 text-xs font-medium transition disabled:opacity-50"
              :class="
                user.enabled
                  ? 'border-rose-200 bg-white text-rose-600 hover:bg-rose-50'
                  : 'border-primary-200 bg-white text-primary-600 hover:bg-primary-50'
              "
              @click="toggleEnabled(user)"
            >
              {{ user.enabled ? '禁用' : '启用' }}
            </button>
          </div>
        </li>
      </ul>
    </section>

    <!-- 角色分配弹层 -->
    <div
      v-if="editing"
      class="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/40 px-4 backdrop-blur-sm"
      @click.self="editing = null"
    >
      <div class="w-full max-w-sm rounded-2xl bg-white p-6 shadow-xl">
        <h3 class="text-base font-semibold text-slate-800">
          分配角色 · {{ editing.nickname || editing.username }}
        </h3>
        <p class="mt-1 text-xs text-slate-400">勾选后保存，至少保留一个角色</p>

        <div class="mt-4 space-y-2">
          <label
            v-for="role in roles"
            :key="role.code"
            class="flex cursor-pointer items-start gap-3 rounded-xl border px-3 py-2.5 transition"
            :class="
              editingRoles.includes(role.code)
                ? 'border-primary-300 bg-primary-50/60'
                : 'border-slate-200 hover:bg-slate-50'
            "
          >
            <input
              type="checkbox"
              class="mt-0.5 h-4 w-4 accent-primary-500"
              :checked="editingRoles.includes(role.code)"
              @change="toggleRole(role.code)"
            />
            <span class="min-w-0">
              <span class="block text-sm font-medium text-slate-700">
                {{ role.name }}
                <span class="ml-1 text-[11px] text-slate-400">{{ role.code }}</span>
              </span>
              <span v-if="role.description" class="mt-0.5 block text-xs text-slate-400">
                {{ role.description }}
              </span>
            </span>
          </label>
        </div>

        <div class="mt-6 flex justify-end gap-2">
          <button
            type="button"
            class="rounded-lg border border-slate-200 bg-white px-4 py-2 text-sm text-slate-600 transition hover:bg-slate-50"
            @click="editing = null"
          >
            取消
          </button>
          <button
            type="button"
            :disabled="saving"
            class="rounded-lg bg-primary-500 px-4 py-2 text-sm font-semibold text-white transition hover:bg-primary-600 disabled:opacity-50"
            @click="saveRoles"
          >
            {{ saving ? '保存中…' : '保存' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>
