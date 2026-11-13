import { beforeEach, describe, expect, it, vi } from 'vitest'

const state = vi.hoisted(() => ({
  guard: undefined as undefined | ((to: unknown) => unknown),
  routes: [] as Array<Record<string, unknown>>,
  auth: { isLoggedIn: false, isAdmin: false },
}))

/**
 * 只拦截 createRouter 以捕获守卫与路由表，其余保持真实依赖。
 * 这样无需 jsdom 导航，也不必加载那些按需导入的页面组件。
 */
vi.mock('vue-router', () => ({
  createWebHistory: vi.fn(() => ({})),
  createRouter: vi.fn((options: { routes: Array<Record<string, unknown>> }) => {
    state.routes = options.routes
    return {
      beforeEach: (fn: (to: unknown) => unknown) => {
        state.guard = fn
      },
    }
  }),
}))

vi.mock('@/stores/auth', () => ({ useAuthStore: () => state.auth }))

import router from '../index'

function navigate(path: string, meta: Record<string, unknown> = {}) {
  return state.guard!({ path, fullPath: path, meta })
}

function routeOf(path: string) {
  return state.routes.find((route) => route.path === path)
}

describe('router/index', () => {
  beforeEach(() => {
    state.auth.isLoggedIn = false
    state.auth.isAdmin = false
  })

  it('模块加载时生成路由表并注册全局守卫', () => {
    expect(typeof state.guard).toBe('function')
    expect(state.routes).toHaveLength(5)
    expect(router).toBeDefined()
  })

  it('根路径与未知路径都重定向到问答页', () => {
    expect(routeOf('/')).toMatchObject({ redirect: '/chat' })
    expect(routeOf('/:pathMatch(.*)*')).toMatchObject({ redirect: '/chat' })
  })

  it('路由元信息标记公开页、登录要求与管理员要求', () => {
    expect(routeOf('/login')?.meta).toMatchObject({ public: true })
    expect(routeOf('/chat')?.meta).toMatchObject({
      requiresAuth: true,
      title: '智能问答',
      desc: '基于文档知识库的检索增强生成',
    })
    expect(routeOf('/admin')?.meta).toMatchObject({
      requiresAuth: true,
      requiresAdmin: true,
      title: '后台管理',
    })
  })

  it('未登录访问问答页时带上 redirect 跳转登录', () => {
    expect(navigate('/chat', { requiresAuth: true })).toEqual({
      path: '/login',
      query: { redirect: '/chat' },
    })
  })

  it('未登录访问后台时同样带上 redirect', () => {
    expect(navigate('/admin', { requiresAuth: true, requiresAdmin: true })).toEqual({
      path: '/login',
      query: { redirect: '/admin' },
    })
  })

  it('redirect 保留带查询串的完整地址', () => {
    expect(
      state.guard!({
        path: '/chat',
        fullPath: '/chat?kb=1',
        meta: { requiresAuth: true },
      }),
    ).toEqual({ path: '/login', query: { redirect: '/chat?kb=1' } })
  })

  it('普通用户访问后台回落到问答页', () => {
    state.auth.isLoggedIn = true

    expect(navigate('/admin', { requiresAuth: true, requiresAdmin: true })).toEqual({
      path: '/chat',
    })
  })

  it('管理员可以访问后台', () => {
    state.auth.isLoggedIn = true
    state.auth.isAdmin = true

    expect(navigate('/admin', { requiresAuth: true, requiresAdmin: true })).toBe(true)
  })

  it('已登录普通用户访问登录页跳问答页', () => {
    state.auth.isLoggedIn = true

    expect(navigate('/login', { public: true })).toEqual({ path: '/chat' })
  })

  it('已登录管理员访问登录页跳后台', () => {
    state.auth.isLoggedIn = true
    state.auth.isAdmin = true

    expect(navigate('/login', { public: true })).toEqual({ path: '/admin' })
  })

  it('未登录时可以停留在登录页', () => {
    expect(navigate('/login', { public: true })).toBe(true)
  })

  it('已登录用户可以访问问答页', () => {
    state.auth.isLoggedIn = true

    expect(navigate('/chat', { requiresAuth: true })).toBe(true)
  })
})
