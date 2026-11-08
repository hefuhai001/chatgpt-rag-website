<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import { useAuthStore } from '@/stores/auth'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const mode = ref<'login' | 'register'>('login')
const username = ref('')
const password = ref('')
const nickname = ref('')
const error = ref('')

const isRegister = computed(() => mode.value === 'register')
const submitText = computed(() => (isRegister.value ? '注册并登录' : '登录'))

function switchMode(next: 'login' | 'register') {
  mode.value = next
  error.value = ''
}

async function submit() {
  error.value = ''
  const name = username.value.trim()
  if (!name || !password.value) {
    error.value = '请输入用户名和密码'
    return
  }
  if (isRegister.value && password.value.length < 6) {
    error.value = '密码长度不能少于 6 位'
    return
  }

  try {
    if (isRegister.value) {
      await auth.signUp(name, password.value, nickname.value.trim() || undefined)
    } else {
      await auth.signIn(name, password.value)
    }
    const redirect = route.query.redirect
    await router.replace(typeof redirect === 'string' && redirect ? redirect : '/chat')
  } catch (e) {
    error.value = e instanceof Error ? e.message : '操作失败，请稍后重试'
  }
}
</script>

<template>
  <div class="relative flex h-dvh w-full items-center justify-center overflow-hidden bg-slate-100 px-4">
    <div class="pointer-events-none absolute -left-24 top-0 h-80 w-80 rounded-full bg-primary-400/25 blur-3xl"></div>
    <div class="pointer-events-none absolute -right-20 bottom-0 h-96 w-96 rounded-full bg-primary-600/15 blur-3xl"></div>

    <div class="relative w-full max-w-md">
      <div class="mb-8 flex flex-col items-center text-center">
        <div
          class="flex h-14 w-14 items-center justify-center rounded-2xl bg-gradient-to-br from-primary-400 to-primary-600 text-white shadow-lg shadow-primary-500/30"
        >
          <span v-icon="'bot'" class="inline-flex h-7 w-7 [&>svg]:h-full [&>svg]:w-full"></span>
        </div>
        <h1 class="mt-4 text-xl font-semibold tracking-tight text-slate-800">企业智能知识库</h1>
        <p class="mt-1 text-xs text-slate-400">Spring AI · RAG 问答系统</p>
      </div>

      <div class="rounded-3xl border border-slate-200 bg-white p-7 shadow-xl shadow-slate-200/60">
        <div class="mb-6 flex rounded-xl bg-slate-100 p-1">
          <button
            type="button"
            class="flex-1 rounded-lg px-3 py-2 text-sm font-medium transition"
            :class="!isRegister ? 'bg-white text-primary-700 shadow-sm' : 'text-slate-500'"
            @click="switchMode('login')"
          >
            登录
          </button>
          <button
            type="button"
            class="flex-1 rounded-lg px-3 py-2 text-sm font-medium transition"
            :class="isRegister ? 'bg-white text-primary-700 shadow-sm' : 'text-slate-500'"
            @click="switchMode('register')"
          >
            注册
          </button>
        </div>

        <form class="space-y-4" @submit.prevent="submit">
          <label class="block">
            <span class="text-xs font-medium text-slate-500">用户名</span>
            <input
              v-model="username"
              type="text"
              autocomplete="username"
              placeholder="3~64 个字符"
              class="mt-1.5 w-full rounded-xl border border-slate-200 bg-slate-50 px-4 py-3 text-sm text-slate-700 outline-none transition placeholder:text-slate-400 focus:border-primary-400 focus:bg-white focus:ring-4 focus:ring-primary-500/15"
            />
          </label>

          <label class="block">
            <span class="text-xs font-medium text-slate-500">密码</span>
            <input
              v-model="password"
              type="password"
              :autocomplete="isRegister ? 'new-password' : 'current-password'"
              placeholder="至少 6 位"
              class="mt-1.5 w-full rounded-xl border border-slate-200 bg-slate-50 px-4 py-3 text-sm text-slate-700 outline-none transition placeholder:text-slate-400 focus:border-primary-400 focus:bg-white focus:ring-4 focus:ring-primary-500/15"
            />
          </label>

          <label v-if="isRegister" class="block">
            <span class="text-xs font-medium text-slate-500">昵称（可选）</span>
            <input
              v-model="nickname"
              type="text"
              placeholder="不填则使用用户名"
              class="mt-1.5 w-full rounded-xl border border-slate-200 bg-slate-50 px-4 py-3 text-sm text-slate-700 outline-none transition placeholder:text-slate-400 focus:border-primary-400 focus:bg-white focus:ring-4 focus:ring-primary-500/15"
            />
          </label>

          <div
            v-if="error"
            class="flex items-start gap-2 rounded-xl bg-rose-50 px-4 py-3 text-sm text-rose-600"
          >
            <span v-icon="'alert-triangle'" class="mt-0.5 inline-flex h-4 w-4 shrink-0 [&>svg]:h-full [&>svg]:w-full"></span>
            <span class="min-w-0 break-words">{{ error }}</span>
          </div>

          <button
            type="submit"
            :disabled="auth.loading"
            class="flex w-full items-center justify-center gap-2 rounded-xl bg-gradient-to-r from-primary-500 to-primary-600 px-4 py-3 text-sm font-semibold text-white shadow-lg shadow-primary-500/30 transition hover:brightness-110 active:scale-[.99] disabled:cursor-not-allowed disabled:opacity-60"
          >
            <span
              v-if="auth.loading"
              v-icon="'loader-circle'"
              class="inline-flex h-4 w-4 animate-spin [&>svg]:h-full [&>svg]:w-full"
            ></span>
            {{ auth.loading ? '处理中…' : submitText }}
          </button>
        </form>

        <p class="mt-5 flex items-center justify-center gap-1.5 text-[11px] text-slate-400">
          <span v-icon="'shield-check'" class="inline-flex h-3.5 w-3.5 [&>svg]:h-full [&>svg]:w-full"></span>
          密码经 BCrypt 加密存储，登录态仅保存在本地浏览器
        </p>
      </div>
    </div>
  </div>
</template>
