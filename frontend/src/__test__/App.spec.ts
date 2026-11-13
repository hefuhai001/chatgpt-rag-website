import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'

const state = vi.hoisted(() => ({
  route: { path: '/chat', fullPath: '/chat', meta: {} as Record<string, unknown> },
  replace: vi.fn(),
  refresh: vi.fn(),
  loadDocs: vi.fn(),
  loadSessions: vi.fn(),
  closeSidebar: vi.fn(),
  sidebarOpen: false,
}))

vi.mock('vue-router', () => ({
  useRoute: () => state.route,
  useRouter: () => ({ replace: state.replace }),
}))

vi.mock('@/stores/auth', () => ({
  useAuthStore: () => ({ isLoggedIn: true, refresh: state.refresh }),
}))
vi.mock('@/stores/chat', () => ({
  useChatStore: () => ({ messages: [], loadSessions: state.loadSessions }),
}))
vi.mock('@/stores/documents', () => ({
  useDocumentsStore: () => ({ load: state.loadDocs }),
}))
vi.mock('@/stores/ui', () => ({
  useUiStore: () => ({
    get sidebarOpen() {
      return state.sidebarOpen
    },
    openSidebar: vi.fn(),
    closeSidebar: state.closeSidebar,
  }),
}))

import App from '../App.vue'

async function mountApp() {
  const wrapper = mount(App, {
    global: {
      directives: { icon: {} },
      stubs: {
        RouterView: { template: '<main>router-view-stub</main>' },
        AppHeader: { template: '<header>header-stub</header>' },
        AppSidebar: { template: '<aside>sidebar-stub</aside>' },
      },
    },
  })
  await flushPromises()
  return wrapper
}

describe('App', () => {
  beforeEach(() => {
    state.route = { path: '/chat', fullPath: '/chat', meta: {} }
    state.sidebarOpen = false
    state.replace.mockReset()
    state.refresh.mockReset().mockResolvedValue({ id: 'u-1' })
    state.loadDocs.mockReset().mockResolvedValue(undefined)
    state.loadSessions.mockReset().mockResolvedValue(undefined)
    state.closeSidebar.mockReset()
  })

  it('公开页面只渲染路由视图，不加载受保护数据', async () => {
    state.route = { path: '/login', fullPath: '/login', meta: { public: true } }

    const wrapper = await mountApp()

    expect(wrapper.text()).toContain('router-view-stub')
    expect(wrapper.text()).not.toContain('header-stub')
    expect(wrapper.text()).not.toContain('sidebar-stub')
    expect(state.refresh).not.toHaveBeenCalled()
    expect(state.loadDocs).not.toHaveBeenCalled()
  })

  it('受保护页面渲染侧边栏与顶栏，并刷新文档与会话', async () => {
    const wrapper = await mountApp()

    expect(wrapper.text()).toContain('header-stub')
    expect(wrapper.text()).toContain('sidebar-stub')
    expect(wrapper.text()).toContain('router-view-stub')
    expect(state.refresh).toHaveBeenCalledTimes(1)
    expect(state.loadDocs).toHaveBeenCalledTimes(1)
    expect(state.loadSessions).toHaveBeenCalledTimes(1)
    expect(state.closeSidebar).toHaveBeenCalled()
  })

  it('令牌失效时带上 redirect 回到登录页且不加载数据', async () => {
    state.refresh.mockResolvedValue(null)
    state.route = {
      path: '/admin',
      fullPath: '/admin?tab=users',
      meta: { requiresAdmin: true },
    }

    await mountApp()

    expect(state.replace).toHaveBeenCalledWith({
      path: '/login',
      query: { redirect: '/admin?tab=users' },
    })
    expect(state.loadDocs).not.toHaveBeenCalled()
    expect(state.loadSessions).not.toHaveBeenCalled()
  })

  it('移动端抽屉打开时显示遮罩，点击遮罩关闭抽屉', async () => {
    state.sidebarOpen = true

    const wrapper = await mountApp()
    const overlay = wrapper.find('.fixed.inset-0.z-30')
    expect(overlay.exists()).toBe(true)

    await overlay.trigger('click')

    expect(state.closeSidebar).toHaveBeenCalled()
  })

  it('抽屉关闭时不渲染遮罩', async () => {
    const wrapper = await mountApp()

    expect(wrapper.find('.z-30').exists()).toBe(false)
  })
})
