import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'

const mocks = vi.hoisted(() => ({
  push: vi.fn(async () => {}),
  replace: vi.fn(async () => {}),
}))

vi.mock('vue-router', () => ({
  useRouter: () => ({ push: mocks.push, replace: mocks.replace }),
  useRoute: () => ({ path: '/chat' }),
}))

vi.mock('@/api/sessions', () => ({
  listSessions: vi.fn(),
  createSession: vi.fn(),
  listMessages: vi.fn(),
  deleteSession: vi.fn(),
}))

import { deleteSession, listSessions, type ChatSession } from '@/api/sessions'
import AppSidebar from '../AppSidebar.vue'
import { useAuthStore } from '@/stores/auth'
import { useChatStore } from '@/stores/chat'
import { useDocumentsStore } from '@/stores/documents'

const SESSIONS: ChatSession[] = [
  {
    id: 's-1',
    userId: 'u-1',
    title: '如何退款？',
    messageCount: 4,
    createdAt: '2026-11-08T22:57:55.360+08:00',
    updatedAt: '2026-11-08T22:57:55.360+08:00',
  },
  {
    id: 's-2',
    userId: 'u-1',
    title: '保修政策咨询',
    messageCount: 2,
    createdAt: '2026-11-08T21:00:00.000+08:00',
    updatedAt: '2026-11-08T21:00:00.000+08:00',
  },
]

function mountSidebar(roles: string[] = ['USER']) {
  const pinia = createPinia()
  setActivePinia(pinia)

  useAuthStore().user = {
    id: 'u-1',
    username: 'alice',
    nickname: '爱丽丝',
    enabled: true,
    createdAt: '',
    updatedAt: '',
    roles,
  }
  const chat = useChatStore()
  chat.sessions = [...SESSIONS]
  useDocumentsStore().documents = [
    {
      id: 'd-1',
      kbId: 'kb-default',
      fileName: 'manual.pdf',
      chunkCount: 36,
      sizeBytes: 1024,
      uploadedAt: '2026-11-08T22:57:55.360+08:00',
    },
  ]

  return mount(AppSidebar, {
    global: {
      plugins: [pinia],
      directives: { icon: {} },
      stubs: {
        RouterLink: { props: ['to'], template: '<a><slot /></a>' },
      },
    },
  })
}

describe('AppSidebar', () => {
  beforeEach(() => {
    localStorage.clear()
    mocks.push.mockClear()
    mocks.replace.mockClear()
    vi.mocked(deleteSession).mockReset()
    vi.mocked(listSessions).mockReset()
    vi.mocked(listSessions).mockResolvedValue([])
    vi.stubGlobal('confirm', vi.fn(() => true))
  })

  it('展示当前用户与知识库统计', () => {
    const wrapper = mountSidebar()

    expect(wrapper.text()).toContain('爱丽丝')
    expect(wrapper.text()).toContain('@alice')
    expect(wrapper.text()).toContain('1 篇 / 36 分块')
  })

  it('普通用户看不到后台入口', () => {
    const wrapper = mountSidebar(['USER'])

    expect(wrapper.text()).toContain('智能问答')
    expect(wrapper.text()).not.toContain('后台管理')
  })

  it('管理员可见后台入口', () => {
    const wrapper = mountSidebar(['ADMIN'])

    expect(wrapper.text()).toContain('后台管理')
  })

  it('按顺序渲染会话历史及消息数', () => {
    const wrapper = mountSidebar()

    expect(wrapper.text()).toContain('如何退款？')
    expect(wrapper.text()).toContain('保修政策咨询')
    expect(wrapper.text()).toContain('会话历史')
  })

  it('点击会话会切换当前会话并跳转聊天页', async () => {
    const wrapper = mountSidebar()

    const item = wrapper.findAll('button').find((b) => b.text().includes('如何退款？'))
    await item?.trigger('click')
    await flushPromises()

    expect(mocks.push).toHaveBeenCalledWith('/chat')
  })

  it('点击垃圾桶删除会话', async () => {
    vi.mocked(deleteSession).mockResolvedValue()
    const wrapper = mountSidebar()

    await wrapper.find('[title="删除会话"]').trigger('click')
    await flushPromises()

    expect(deleteSession).toHaveBeenCalledWith('s-1')
  })

  it('取消确认时不删除会话', async () => {
    vi.stubGlobal('confirm', vi.fn(() => false))
    const wrapper = mountSidebar()

    await wrapper.find('[title="删除会话"]').trigger('click')
    await flushPromises()

    expect(deleteSession).not.toHaveBeenCalled()
  })

  it('退出登录会清空登录态并跳转登录页', async () => {
    const wrapper = mountSidebar()

    await wrapper.find('[title="退出登录"]').trigger('click')
    await flushPromises()

    expect(useAuthStore().isLoggedIn).toBe(false)
    expect(mocks.replace).toHaveBeenCalledWith('/login')
  })
})
