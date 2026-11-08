import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'

vi.mock('@/api/users', () => ({
  login: vi.fn(),
  register: vi.fn(),
  getUser: vi.fn(),
}))

import { login as loginApi, register as registerApi, type UserProfile } from '@/api/users'
import { useAuthStore } from './auth'

const ALICE: UserProfile = {
  id: 'u-1',
  username: 'alice',
  nickname: '爱丽丝',
  enabled: true,
  createdAt: '2026-11-08T22:57:55.360+08:00',
  updatedAt: '2026-11-08T22:57:55.360+08:00',
}

describe('stores/auth', () => {
  beforeEach(() => {
    localStorage.clear()
    setActivePinia(createPinia())
    vi.mocked(loginApi).mockReset()
    vi.mocked(registerApi).mockReset()
  })

  it('没有本地缓存时是未登录状态', () => {
    const auth = useAuthStore()

    expect(auth.isLoggedIn).toBe(false)
    expect(auth.displayName).toBe('')
  })

  it('从 localStorage 恢复登录态', () => {
    localStorage.setItem('rag.user', JSON.stringify(ALICE))

    const auth = useAuthStore()

    expect(auth.isLoggedIn).toBe(true)
    expect(auth.user?.username).toBe('alice')
    expect(auth.displayName).toBe('爱丽丝')
  })

  it('本地缓存损坏时按未登录处理', () => {
    localStorage.setItem('rag.user', '{not-json')

    expect(useAuthStore().isLoggedIn).toBe(false)
  })

  it('登录成功后持久化用户信息', async () => {
    vi.mocked(loginApi).mockResolvedValue(ALICE)
    const auth = useAuthStore()

    await auth.signIn('alice', '123456')

    expect(loginApi).toHaveBeenCalledWith('alice', '123456')
    expect(auth.isLoggedIn).toBe(true)
    expect(auth.loading).toBe(false)
    expect(JSON.parse(localStorage.getItem('rag.user') ?? '{}')).toMatchObject({ id: 'u-1' })
  })

  it('登录失败时透传错误且保持未登录', async () => {
    vi.mocked(loginApi).mockRejectedValue(new Error('用户名或密码错误'))
    const auth = useAuthStore()

    await expect(auth.signIn('alice', 'wrong')).rejects.toThrow('用户名或密码错误')
    expect(auth.isLoggedIn).toBe(false)
    expect(auth.loading).toBe(false)
    expect(localStorage.getItem('rag.user')).toBeNull()
  })

  it('注册成功后直接进入登录态', async () => {
    vi.mocked(registerApi).mockResolvedValue(ALICE)
    const auth = useAuthStore()

    await auth.signUp('alice', '123456', '爱丽丝')

    expect(registerApi).toHaveBeenCalledWith('alice', '123456', '爱丽丝')
    expect(auth.user?.id).toBe('u-1')
  })

  it('昵称为空时 displayName 回退到用户名', async () => {
    vi.mocked(loginApi).mockResolvedValue({ ...ALICE, nickname: '' })
    const auth = useAuthStore()

    await auth.signIn('alice', '123456')

    expect(auth.displayName).toBe('alice')
  })

  it('退出登录会清理本地缓存', async () => {
    vi.mocked(loginApi).mockResolvedValue(ALICE)
    const auth = useAuthStore()
    await auth.signIn('alice', '123456')

    auth.signOut()

    expect(auth.isLoggedIn).toBe(false)
    expect(localStorage.getItem('rag.user')).toBeNull()
  })
})
