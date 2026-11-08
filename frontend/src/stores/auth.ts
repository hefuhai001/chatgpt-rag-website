import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { login as loginApi, register as registerApi, type UserProfile } from '@/api/users'

const STORAGE_KEY = 'rag.user'

function readStoredUser(): UserProfile | null {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return null
    const parsed: unknown = JSON.parse(raw)
    if (parsed && typeof parsed === 'object' && 'id' in parsed && 'username' in parsed) {
      return parsed as UserProfile
    }
    return null
  } catch {
    return null
  }
}

/**
 * 登录态（演示级：后端不签发 token，这里把用户信息存 localStorage 作为会话标识）
 */
export const useAuthStore = defineStore('auth', () => {
  const user = ref<UserProfile | null>(readStoredUser())
  const loading = ref(false)

  const isLoggedIn = computed(() => user.value !== null)
  const displayName = computed(() => user.value?.nickname || user.value?.username || '')

  function persist(profile: UserProfile) {
    user.value = profile
    localStorage.setItem(STORAGE_KEY, JSON.stringify(profile))
  }

  async function signIn(username: string, password: string) {
    loading.value = true
    try {
      persist(await loginApi(username, password))
    } finally {
      loading.value = false
    }
  }

  async function signUp(username: string, password: string, nickname?: string) {
    loading.value = true
    try {
      persist(await registerApi(username, password, nickname))
    } finally {
      loading.value = false
    }
  }

  function signOut() {
    user.value = null
    localStorage.removeItem(STORAGE_KEY)
  }

  return { user, loading, isLoggedIn, displayName, signIn, signUp, signOut }
})
