import { describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'

vi.mock('@/components/admin/AdminDocumentsPanel.vue', () => ({
  default: { name: 'AdminDocumentsPanel', template: '<div>documents-panel</div>' },
}))
vi.mock('@/components/admin/AdminSuggestedQuestionsPanel.vue', () => ({
  default: { name: 'AdminSuggestedQuestionsPanel', template: '<div>questions-panel</div>' },
}))
vi.mock('@/components/admin/AdminUsersPanel.vue', () => ({
  default: { name: 'AdminUsersPanel', template: '<div>users-panel</div>' },
}))
vi.mock('@/components/admin/AdminRolesPanel.vue', () => ({
  default: { name: 'AdminRolesPanel', template: '<div>roles-panel</div>' },
}))

import AdminView from '../AdminView.vue'

function mountView() {
  return mount(AdminView, { global: { directives: { icon: {} } } })
}

function tab(wrapper: ReturnType<typeof mountView>, label: string) {
  return wrapper.findAll('nav button').find((button) => button.text().includes(label))
}

describe('AdminView', () => {
  it('渲染四个后台页签', () => {
    const wrapper = mountView()
    const labels = wrapper.findAll('nav button').map((button) => button.text())

    expect(labels).toHaveLength(4)
    expect(labels.join(' ')).toContain('知识库文档')
    expect(labels.join(' ')).toContain('推荐问题')
    expect(labels.join(' ')).toContain('用户管理')
    expect(labels.join(' ')).toContain('角色管理')
  })

  it('默认展示知识库文档面板且高亮对应页签', () => {
    const wrapper = mountView()

    expect(wrapper.text()).toContain('documents-panel')
    expect(tab(wrapper, '知识库文档')?.classes()).toContain('bg-primary-500')
  })

  it('点击页签切换到对应面板', async () => {
    const wrapper = mountView()

    await tab(wrapper, '用户管理')?.trigger('click')

    expect(wrapper.text()).toContain('users-panel')
    expect(wrapper.text()).not.toContain('documents-panel')
    expect(tab(wrapper, '用户管理')?.classes()).toContain('bg-primary-500')
    expect(tab(wrapper, '知识库文档')?.classes()).not.toContain('bg-primary-500')
  })

  it('可以在四个面板之间来回切换', async () => {
    const wrapper = mountView()

    for (const [label, marker] of [
      ['推荐问题', 'questions-panel'],
      ['角色管理', 'roles-panel'],
      ['知识库文档', 'documents-panel'],
    ] as const) {
      await tab(wrapper, label)?.trigger('click')
      expect(wrapper.text()).toContain(marker)
    }
  })
})
