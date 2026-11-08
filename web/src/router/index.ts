import { createRouter, createWebHistory } from 'vue-router'

const router = createRouter({
  history: createWebHistory(import.meta.env.BASE_URL),
  routes: [
    { path: '/', redirect: '/chat' },
    {
      path: '/chat',
      name: 'chat',
      component: () => import('@/views/ChatView.vue'),
      meta: { title: '智能问答', desc: '基于文档知识库的检索增强生成' },
    },
    {
      path: '/docs',
      name: 'docs',
      component: () => import('@/views/DocsView.vue'),
      meta: { title: '文档管理', desc: '上传、查看与删除知识库文档' },
    },
    { path: '/:pathMatch(.*)*', redirect: '/chat' },
  ],
})

export default router
