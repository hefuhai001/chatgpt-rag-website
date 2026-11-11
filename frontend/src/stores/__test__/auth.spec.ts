import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api/users', () => ({
  login: vi.fn(),
  register: vi.fn(),
  getMe: vi.fn(),
  logout: vi.fn(),
}))

import { getAuthToken } from '@/api/http'
import {
  getMe as getMeApi,
  login as loginApi,
  logout as logoutApi,
  register as registerApi,
  type AuthResult,
  type UserProfile,
} from '@/api/users'
import { useAuthStore } from '../auth'

const ALICE: UserProfile = {
  id: 'u-1',
  username: 'alice',
  nickname: '爱丽丝',
  enabled: true,
  createdAt: '2026-11-08T22:57:55.360+08:00',
  updatedAt: '2026-11-08T22:57:55.360+08:00',
  roles: ['USER'],
}

function authResult(profile: UserProfile = ALICE): AuthResult {
  return { token: 'token-u-1', user: profile }
}

describe('stores/auth', () => {
  beforeEach(() => {
    localStorage.clear()
    setActivePinia(createPinia())
    vi.mocked(loginApi).mockReset()
    vi.mocked(registerApi).mockReset()
    vi.mocked(getMeApi).mockReset()
    vi.mocked(logoutApi).mockReset()
    vi.mocked(logoutApi).mockResolvedValue({ message: '已退出登录' })
  })

  it('没有本地缓存时是未登录状态', () => {
    const auth = useAuthStore()

    expect(auth.isLoggedIn).toBe(false)
    expect(auth.displayName).toBe('')
  })

  it('有令牌和用户缓存时恢复登录态', () => {
    localStorage.setItem('rag.token', 'token-u-1')
    localStorage.setItem('rag.user', JSON.stringify(ALICE))

    const auth = useAuthStore()

    expect(auth.isLoggedIn).toBe(true)
    expect(auth.user?.username).toBe('alice')
    expect(auth.displayName).toBe('爱丽丝')
  })

  it('只有用户缓存没有令牌时按未登录处理', () => {
    localStorage.setItem('rag.user', JSON.stringify(ALICE))

    expect(useAuthStore().isLoggedIn).toBe(false)
  })

  it('本地缓存损坏时按未登录处理', () => {
    localStorage.setItem('rag.token', 'token-u-1')
    localStorage.setItem('rag.user', '{not-json')

    expect(useAuthStore().isLoggedIn).toBe(false)
  })

  it('登录成功后持久化令牌与用户信息', async () => {
    vi.mocked(loginApi).mockResolvedValue(authResult())
    const auth = useAuthStore()

    await auth.signIn('alice', '123456')

    expect(loginApi).toHaveBeenCalledWith('alice', '123456')
    expect(auth.isLoggedIn).toBe(true)
    expect(auth.loading).toBe(false)
    expect(getAuthToken()).toBe('token-u-1')
    expect(JSON.parse(localStorage.getItem('rag.user') ?? '{}')).toMatchObject({ id: 'u-1' })
  })

  it('登录失败时透传错误且保持未登录', async () => {
    vi.mocked(loginApi).mockRejectedValue(new Error('用户名或密码错误'))
    const auth = useAuthStore()

    await expect(auth.signIn('alice', 'wrong')).rejects.toThrow('用户名或密码错误')
    expect(auth.isLoggedIn).toBe(false)
    expect(auth.loading).toBe(false)
    expect(getAuthToken()).toBeNull()
  })

  it('注册成功后直接进入登录态', async () => {
    vi.mocked(registerApi).mockResolvedValue(authResult())
    const auth = useAuthStore()

    await auth.signUp('alice', '123456', '爱丽丝')

    expect(registerApi).toHaveBeenCalledWith('alice', '123456', '爱丽丝')
    expect(auth.user?.id).toBe('u-1')
  })

  it('普通用户不是管理员', async () => {
    vi.mocked(loginApi).mockResolvedValue(authResult())
    const auth = useAuthStore()

    await auth.signIn('alice', '123456')

    expect(auth.isAdmin).toBe(false)
  })

  it('角色含 ADMIN 时 isAdmin 为真', async () => {
    vi.mocked(loginApi).mockResolvedValue(authResult({ ...ALICE, roles: ['ADMIN', 'USER'] }))
    const auth = useAuthStore()

    await auth.signIn('alice', '123456')

    expect(auth.isAdmin).toBe(true)
  })

  it('旧缓存没有 roles 字段时按非管理员处理', () => {
    const legacy: UserProfile = { ...ALICE }
    delete legacy.roles
    localStorage.setItem('rag.token', 'token-u-1')
    localStorage.setItem('rag.user', JSON.stringify(legacy))

    expect(useAuthStore().isAdmin).toBe(false)
  })

  it('昵称为空时 displayName 回退到用户名', async () => {
    vi.mocked(loginApi).mockResolvedValue(authResult({ ...ALICE, nickname: '' }))
    const auth = useAuthStore()

    await auth.signIn('alice', '123456')

    expect(auth.displayName).toBe('alice')
  })

  it('退出登录会清理本地缓存并撤销服务端令牌', async () => {
    vi.mocked(loginApi).mockResolvedValue(authResult())
    const auth = useAuthStore()
    await auth.signIn('alice', '123456')

    auth.signOut()

    expect(auth.isLoggedIn).toBe(false)
    expect(localStorage.getItem('rag.user')).toBeNull()
    expect(getAuthToken()).toBeNull()
    expect(logoutApi).toHaveBeenCalled()
  })

  it('refresh 用令牌换回最新用户信息', async () => {
    localStorage.setItem('rag.token', 'token-u-1')
    vi.mocked(getMeApi).mockResolvedValue({ ...ALICE, nickname: '新昵称' })
    const auth = useAuthStore()

    const profile = await auth.refresh()

    expect(profile?.nickname).toBe('新昵称')
    expect(auth.displayName).toBe('新昵称')
  })

  it('refresh 遇到失效令牌会清空登录态', async () => {
    localStorage.setItem('rag.token', 'expired')
    vi.mocked(getMeApi).mockRejectedValue(new Error('登录已过期，请重新登录'))
    const auth = useAuthStore()

    const profile = await auth.refresh()

    expect(profile).toBeNull()
    expect(auth.isLoggedIn).toBe(false)
    expect(getAuthToken()).toBeNull()
  })
})
