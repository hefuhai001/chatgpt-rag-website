import { computed, ref } from 'vue'
import { defineStore } from 'pinia'

import { setAuthToken, getAuthToken } from '@/api/http'
import {
  getMe,
  login as loginApi,
  logout as logoutApi,
  register as registerApi,
  type AuthResult,
  type UserProfile,
} from '@/api/users'

const STORAGE_KEY = 'rag.user'

function readStoredUser(): UserProfile | null {
  // 没有令牌时即使残留了用户信息也按未登录处理，避免"看起来登录了但请求全 401"
  if (!getAuthToken()) return null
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
 * 登录态：令牌存 localStorage，由 api/http 统一注入 Authorization 头。
 * 服务端令牌存在内存中，重启后失效，此时可以使用 getMe() 校验后重新登录。
 */
export const useAuthStore = defineStore('auth', () => {
  const user = ref<UserProfile | null>(readStoredUser())
  const loading = ref(false)

  const isLoggedIn = computed(() => user.value !== null)
  const displayName = computed(() => user.value?.nickname || user.value?.username || '')
  /** 是否具备后台权限（角色由后端下发，旧缓存没有 roles 时按无权限处理） */
  const isAdmin = computed(() => user.value?.roles?.includes('ADMIN') ?? false)

  function persist(result: AuthResult) {
    setAuthToken(result.token)
    user.value = result.user
    localStorage.setItem(STORAGE_KEY, JSON.stringify(result.user))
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

  /** 用当前令牌拉取用户信息，令牌失效时清空登录态 */
  async function refresh() {
    if (!getAuthToken()) {
      signOut()
      return null
    }
    try {
      const profile = await getMe()
      user.value = profile
      localStorage.setItem(STORAGE_KEY, JSON.stringify(profile))
      return profile
    } catch {
      signOut()
      return null
    }
  }

  function signOut() {
    // 先发起撤销请求（此时令牌还在），再清理本地状态
    const revoke = getAuthToken() ? logoutApi().catch(() => undefined) : Promise.resolve()
    user.value = null
    localStorage.removeItem(STORAGE_KEY)
    setAuthToken(null)
    void revoke
  }

  return { user, loading, isLoggedIn, isAdmin, displayName, signIn, signUp, refresh, signOut }
})
