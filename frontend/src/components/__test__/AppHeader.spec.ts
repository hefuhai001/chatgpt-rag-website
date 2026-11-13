import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'

const mocks = vi.hoisted(() => ({
  replace: vi.fn(),
  meta: {} as Record<string, unknown>,
}))

vi.mock('vue-router', () => ({
  useRoute: () => ({ meta: mocks.meta }),
  useRouter: () => ({ replace: mocks.replace }),
}))

vi.mock('@/api/users', () => ({
  login: vi.fn(),
  register: vi.fn(),
  getMe: vi.fn(),
  logout: vi.fn(),
}))

import { logout } from '@/api/users'
import AppHeader from '../AppHeader.vue'
import { useAuthStore } from '@/stores/auth'
import { useUiStore } from '@/stores/ui'
import type { UserProfile } from '@/api/users'

const ALICE: UserProfile = {
  id: 'u-1',
  username: 'alice',
  nickname: '爱丽丝',
  enabled: true,
  createdAt: '',
  updatedAt: '',
  roles: ['USER'],
}

function mountHeader(user: UserProfile | null = ALICE) {
  const pinia = createPinia()
  setActivePinia(pinia)
  useAuthStore().user = user
  return mount(AppHeader, { global: { plugins: [pinia], directives: { icon: {} } } })
}

describe('AppHeader', () => {
  beforeEach(() => {
    localStorage.clear()
    mocks.meta = {}
    mocks.replace.mockReset()
    vi.mocked(logout).mockReset()
    vi.mocked(logout).mockResolvedValue({ message: '已退出登录' })
  })

  it('展示路由元信息中的标题与描述', () => {
    mocks.meta = { title: '智能问答', desc: '基于文档知识库的检索增强生成' }

    const wrapper = mountHeader()

    expect(wrapper.find('h1').text()).toBe('智能问答')
    expect(wrapper.text()).toContain('基于文档知识库的检索增强生成')
  })

  it('路由没有元信息时标题与描述留空', () => {
    const wrapper = mountHeader()

    expect(wrapper.find('h1').text()).toBe('')
  })

  it('头像首字母取昵称并转大写', () => {
    const wrapper = mountHeader({ ...ALICE, nickname: 'alice' })

    expect(wrapper.text()).toContain('A')
    expect(wrapper.text()).toContain('alice')
  })

  it('昵称为空时头像回退到用户名首字母', () => {
    const wrapper = mountHeader({ ...ALICE, nickname: '' })

    expect(wrapper.text()).toContain('A')
  })

  it('没有用户信息时用问号占位', () => {
    const wrapper = mountHeader(null)

    expect(wrapper.text()).toContain('?')
  })

  it('点击菜单按钮打开移动端抽屉', async () => {
    const wrapper = mountHeader()

    await wrapper.find('[aria-label="打开菜单"]').trigger('click')

    expect(useUiStore().sidebarOpen).toBe(true)
  })

  it('退出登录会清空登录态并跳转登录页', async () => {
    const wrapper = mountHeader()

    await wrapper.findAll('button')[1]!.trigger('click')
    await flushPromises()

    expect(useAuthStore().isLoggedIn).toBe(false)
    expect(mocks.replace).toHaveBeenCalledWith('/login')
  })

  it('展示当前使用的模型名称', () => {
    expect(mountHeader().text()).toContain('deepseek-chat')
  })
})
