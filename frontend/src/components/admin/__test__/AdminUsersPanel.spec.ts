import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'

vi.mock('@/api/admin', () => ({
  listChunkStrategies: vi.fn(),
  listKnowledgeBases: vi.fn(),
  createKnowledgeBase: vi.fn(),
  updateKnowledgeBase: vi.fn(),
  deleteKnowledgeBase: vi.fn(),
  listDocuments: vi.fn(),
  uploadDocument: vi.fn(),
  deleteDocument: vi.fn(),
  clearDocuments: vi.fn(),
  listSuggestedQuestions: vi.fn(),
  createSuggestedQuestion: vi.fn(),
  updateSuggestedQuestion: vi.fn(),
  deleteSuggestedQuestion: vi.fn(),
  listUsers: vi.fn(),
  setUserEnabled: vi.fn(),
  assignUserRoles: vi.fn(),
  listRoles: vi.fn(),
  createRole: vi.fn(),
  updateRole: vi.fn(),
  deleteRole: vi.fn(),
}))

import {
  assignUserRoles,
  listRoles,
  listUsers,
  setUserEnabled,
  type AdminUser,
  type RoleInfo,
} from '@/api/admin'
import AdminUsersPanel from '../AdminUsersPanel.vue'

const USER: AdminUser = {
  id: 'u-1',
  username: 'alice',
  nickname: '爱丽丝',
  enabled: true,
  roles: ['USER'],
  createdAt: '2026-11-08T12:00:00.000Z',
  updatedAt: '2026-11-08T12:00:00.000Z',
}

const ROLES: RoleInfo[] = [
  { id: 'r-1', code: 'USER', name: '普通用户', description: '可提问', builtIn: true, userCount: 3, createdAt: '' },
  { id: 'r-2', code: 'ADMIN', name: '管理员', description: '可进后台', builtIn: true, userCount: 1, createdAt: '' },
]

function button(wrapper: VueWrapper, label: string) {
  return wrapper.findAll('button').find((item) => item.text().trim() === label)
}

async function mountPanel() {
  const wrapper = mount(AdminUsersPanel, { global: { directives: { icon: {} } } })
  await flushPromises()
  return wrapper
}

describe('AdminUsersPanel', () => {
  beforeEach(() => {
    vi.mocked(listUsers).mockReset().mockResolvedValue([USER])
    vi.mocked(listRoles).mockReset().mockResolvedValue(ROLES)
    vi.mocked(setUserEnabled).mockReset().mockResolvedValue({ ...USER, enabled: false })
    vi.mocked(assignUserRoles).mockReset().mockResolvedValue({ ...USER, roles: ['USER', 'ADMIN'] })
  })

  it('加载后展示用户、角色与格式化后的注册日期', async () => {
    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('1 人')
    expect(wrapper.text()).toContain('爱丽丝')
    expect(wrapper.text()).toContain('@alice')
    expect(wrapper.text()).toContain('2026-11-08')
    expect(wrapper.text()).toContain('USER')
  })

  it('无效日期原样展示', async () => {
    vi.mocked(listUsers).mockResolvedValue([{ ...USER, createdAt: 'not-a-date' }])

    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('not-a-date')
  })

  it('没有角色时显示占位文案', async () => {
    vi.mocked(listUsers).mockResolvedValue([{ ...USER, roles: [] }])

    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('无角色')
  })

  it('加载失败时展示错误信息', async () => {
    vi.mocked(listUsers).mockRejectedValue(new Error('无权访问'))

    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('无权访问')
  })

  it('刷新按钮会重新拉取列表', async () => {
    const wrapper = await mountPanel()

    await button(wrapper, '刷新')?.trigger('click')
    await flushPromises()

    expect(listUsers).toHaveBeenCalledTimes(2)
  })

  it('禁用用户会调用接口并更新该行', async () => {
    const wrapper = await mountPanel()

    await button(wrapper, '禁用')?.trigger('click')
    await flushPromises()

    expect(setUserEnabled).toHaveBeenCalledWith('u-1', false)
    expect(wrapper.text()).toContain('alice 已禁用')
    expect(wrapper.text()).toContain('已禁用')
  })

  it('切换用户状态失败时展示错误', async () => {
    vi.mocked(setUserEnabled).mockRejectedValue(new Error('不能禁用自己'))
    const wrapper = await mountPanel()

    await button(wrapper, '禁用')?.trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('不能禁用自己')
  })

  it('打开角色分配弹层时回显已有角色', async () => {
    const wrapper = await mountPanel()

    await button(wrapper, '分配角色')?.trigger('click')

    expect(wrapper.text()).toContain('分配角色 · 爱丽丝')
    const checkboxes = wrapper.findAll('input[type="checkbox"]')
    expect(checkboxes).toHaveLength(2)
    expect((checkboxes[0]!.element as HTMLInputElement).checked).toBe(true)
    expect((checkboxes[1]!.element as HTMLInputElement).checked).toBe(false)
  })

  it('至少保留一个角色，清空后不会提交', async () => {
    const wrapper = await mountPanel()
    await button(wrapper, '分配角色')?.trigger('click')

    const checkboxes = wrapper.findAll('input[type="checkbox"]')
    await checkboxes[0]?.setValue(false)
    await button(wrapper, '保存')?.trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('请至少选择一个角色')
    expect(assignUserRoles).not.toHaveBeenCalled()
  })

  it('勾选角色后保存会提交完整角色列表', async () => {
    const wrapper = await mountPanel()
    await button(wrapper, '分配角色')?.trigger('click')

    await wrapper.findAll('input[type="checkbox"]')[1]?.setValue(true)
    await button(wrapper, '保存')?.trigger('click')
    await flushPromises()

    expect(assignUserRoles).toHaveBeenCalledWith('u-1', ['USER', 'ADMIN'])
    expect(wrapper.text()).toContain('的角色已更新')
    expect(wrapper.text()).not.toContain('分配角色 · 爱丽丝')
  })

  it('保存角色失败时展示错误', async () => {
    vi.mocked(assignUserRoles).mockRejectedValue(new Error('角色不存在'))
    const wrapper = await mountPanel()
    await button(wrapper, '分配角色')?.trigger('click')

    await button(wrapper, '保存')?.trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('角色不存在')
  })
})
