import { createRouter, createWebHistory } from 'vue-router'

import { useAuthStore } from '@/stores/auth'

/**
 * 路由分两类：
 * - 用户端：/chat（智能问答）
 * - 管理端：/admin（知识库文档、用户、角色），需 meta.requiresAdmin
 */
const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/LoginView.vue'),
      meta: { public: true },
    },
    { path: '/', redirect: '/chat' },
    {
      path: '/chat',
      name: 'chat',
      component: () => import('@/views/ChatView.vue'),
      meta: { requiresAuth: true, title: '智能问答', desc: '基于文档知识库的检索增强生成' },
    },
    {
      path: '/admin',
      name: 'admin',
      component: () => import('@/views/AdminView.vue'),
      meta: {
        requiresAuth: true,
        requiresAdmin: true,
        title: '后台管理',
        desc: '管理知识库文档、用户与角色',
      },
    },
    { path: '/:pathMatch(.*)*', redirect: '/chat' },
  ],
})

router.beforeEach((to) => {
  const auth = useAuthStore()

  if (to.meta.requiresAuth && !auth.isLoggedIn) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }
  // 非管理员访问后台时回落到问答页，避免出现空白的无权限页面
  if (to.meta.requiresAdmin && !auth.isAdmin) {
    return { path: '/chat' }
  }
  if (to.path === '/login' && auth.isLoggedIn) {
    return { path: auth.isAdmin ? '/admin' : '/chat' }
  }
  return true
})

export default router
