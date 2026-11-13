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

import { createRole, deleteRole, listRoles, updateRole, type RoleInfo } from '@/api/admin'
import AdminRolesPanel from '../AdminRolesPanel.vue'

const EDITOR: RoleInfo = {
  id: 'r-1',
  code: 'EDITOR',
  name: '内容编辑',
  description: '可维护知识库',
  builtIn: false,
  userCount: 2,
  createdAt: '',
}

const ADMIN: RoleInfo = {
  id: 'r-2',
  code: 'ADMIN',
  name: '管理员',
  description: '',
  builtIn: true,
  userCount: 1,
  createdAt: '',
}

function button(wrapper: VueWrapper, label: string) {
  return wrapper.findAll('button').find((item) => item.text().trim() === label)
}

async function mountPanel() {
  const wrapper = mount(AdminRolesPanel, { global: { directives: { icon: {} } } })
  await flushPromises()
  return wrapper
}

describe('AdminRolesPanel', () => {
  beforeEach(() => {
    vi.stubGlobal('confirm', vi.fn(() => true))
    vi.mocked(listRoles).mockReset().mockResolvedValue([EDITOR, ADMIN])
    vi.mocked(createRole).mockReset().mockResolvedValue({ ...EDITOR, id: 'r-3', code: 'AUDITOR' })
    vi.mocked(updateRole).mockReset().mockResolvedValue({ ...EDITOR, name: '资深编辑' })
    vi.mocked(deleteRole).mockReset().mockResolvedValue(undefined)
  })

  it('加载后展示角色、内置标记与用户数', async () => {
    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('2 个')
    expect(wrapper.text()).toContain('内容编辑')
    expect(wrapper.text()).toContain('EDITOR')
    expect(wrapper.text()).toContain('内置')
    expect(wrapper.text()).toContain('2 个用户')
    expect(wrapper.text()).toContain('暂无说明')
  })

  it('加载失败时展示错误信息', async () => {
    vi.mocked(listRoles).mockRejectedValue(new Error('无权访问'))

    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('无权访问')
  })

  it('新建角色会提交表单并追加到列表', async () => {
    const wrapper = await mountPanel()
    const inputs = wrapper.findAll('form input')

    await inputs[0]?.setValue('AUDITOR')
    await inputs[1]?.setValue('审计员')
    await inputs[2]?.setValue('只读')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(createRole).toHaveBeenCalledWith({
      code: 'AUDITOR',
      name: '审计员',
      description: '只读',
    })
    expect(wrapper.text()).toContain('角色 AUDITOR 已创建')
    expect(wrapper.text()).toContain('3 个')
    expect((inputs[0]!.element as HTMLInputElement).value).toBe('')
  })

  it('新建角色失败时展示错误', async () => {
    vi.mocked(createRole).mockRejectedValue(new Error('编码已存在'))
    const wrapper = await mountPanel()

    await wrapper.findAll('form input')[0]?.setValue('EDITOR')
    await wrapper.findAll('form input')[1]?.setValue('重复编码')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(wrapper.text()).toContain('编码已存在')
  })

  it('编辑角色会保存名称与说明', async () => {
    const wrapper = await mountPanel()

    await button(wrapper, '编辑')?.trigger('click')
    const inputs = wrapper.findAll('li input')
    expect(inputs).toHaveLength(2)

    await inputs[0]?.setValue('资深编辑')
    await inputs[1]?.setValue('新说明')
    await button(wrapper, '保存')?.trigger('click')
    await flushPromises()

    expect(updateRole).toHaveBeenCalledWith('r-1', {
      name: '资深编辑',
      description: '新说明',
    })
    expect(wrapper.text()).toContain('角色 EDITOR 已更新')
  })

  it('编辑失败时展示错误并停留在编辑态', async () => {
    vi.mocked(updateRole).mockRejectedValue(new Error('保存失败：名称重复'))
    const wrapper = await mountPanel()

    await button(wrapper, '编辑')?.trigger('click')
    await button(wrapper, '保存')?.trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('保存失败：名称重复')
    expect(wrapper.findAll('li input')).toHaveLength(2)
  })

  it('取消编辑回到展示态', async () => {
    const wrapper = await mountPanel()

    await button(wrapper, '编辑')?.trigger('click')
    await button(wrapper, '取消')?.trigger('click')

    expect(wrapper.findAll('li input')).toHaveLength(0)
    expect(wrapper.text()).toContain('内容编辑')
  })

  it('内置角色的删除按钮被禁用', async () => {
    const wrapper = await mountPanel()
    const deleteButtons = wrapper.findAll('button').filter((item) => item.text().trim() === '删除')

    expect(deleteButtons[0]?.attributes('disabled')).toBeUndefined()
    expect(deleteButtons[1]?.attributes('disabled')).toBeDefined()
  })

  it('确认删除后从列表移除角色', async () => {
    const wrapper = await mountPanel()
    const target = wrapper.findAll('button').find((item) => item.text().trim() === '删除')

    await target?.trigger('click')
    await flushPromises()

    expect(deleteRole).toHaveBeenCalledWith('r-1')
    expect(wrapper.text()).toContain('角色 EDITOR 已删除')
    expect(wrapper.text()).toContain('1 个')
  })

  it('取消确认时不删除角色', async () => {
    vi.stubGlobal('confirm', vi.fn(() => false))
    const wrapper = await mountPanel()

    await button(wrapper, '删除')?.trigger('click')
    await flushPromises()

    expect(deleteRole).not.toHaveBeenCalled()
  })

  it('刷新按钮会重新拉取角色列表', async () => {
    const wrapper = await mountPanel()

    await button(wrapper, '刷新')?.trigger('click')
    await flushPromises()

    expect(listRoles).toHaveBeenCalledTimes(2)
  })
})
