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
  createSuggestedQuestion,
  deleteSuggestedQuestion,
  listSuggestedQuestions,
  updateSuggestedQuestion,
} from '@/api/admin'
import type { SuggestedQuestion } from '@/api/rag'
import AdminSuggestedQuestionsPanel from '../AdminSuggestedQuestionsPanel.vue'

const QUESTION: SuggestedQuestion = {
  id: 'q-1',
  label: '产品保修期',
  question: '产品保修期是多久？',
  icon: 'shield-check',
  sortOrder: 10,
  enabled: true,
  createdAt: '2026-11-08T12:00:00.000Z',
}

const CREATED: SuggestedQuestion = {
  ...QUESTION,
  id: 'q-2',
  label: '如何退款',
  question: '怎么退款？',
  sortOrder: 1,
  createdAt: '2026-11-09T12:00:00.000Z',
}

function button(wrapper: VueWrapper, label: string) {
  return wrapper.findAll('button').find((item) => item.text().trim() === label)
}

async function mountPanel() {
  const wrapper = mount(AdminSuggestedQuestionsPanel, { global: { directives: { icon: {} } } })
  await flushPromises()
  return wrapper
}

describe('AdminSuggestedQuestionsPanel', () => {
  beforeEach(() => {
    vi.stubGlobal('confirm', vi.fn(() => true))
    vi.mocked(listSuggestedQuestions).mockReset().mockResolvedValue([QUESTION])
    vi.mocked(createSuggestedQuestion).mockReset().mockResolvedValue(CREATED)
    vi.mocked(updateSuggestedQuestion).mockReset().mockResolvedValue({ ...QUESTION, label: '新标签' })
    vi.mocked(deleteSuggestedQuestion).mockReset().mockResolvedValue(undefined)
  })

  it('加载后展示推荐问题、排序值与问题文本', async () => {
    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('1 条')
    expect(wrapper.text()).toContain('产品保修期')
    expect(wrapper.text()).toContain('排序 10')
    expect(wrapper.text()).toContain('产品保修期是多久？')
  })

  it('隐藏的问题带有标记', async () => {
    vi.mocked(listSuggestedQuestions).mockResolvedValue([{ ...QUESTION, enabled: false }])

    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('已隐藏')
    expect(button(wrapper, '展示')).toBeDefined()
  })

  it('列表为空时显示引导文案', async () => {
    vi.mocked(listSuggestedQuestions).mockResolvedValue([])

    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('还没有推荐问题')
  })

  it('加载失败时展示错误信息', async () => {
    vi.mocked(listSuggestedQuestions).mockRejectedValue(new Error('加载失败：服务不可用'))

    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('加载失败：服务不可用')
  })

  it('新建时可选字段留空不会传给后端', async () => {
    const wrapper = await mountPanel()
    const inputs = wrapper.findAll('form input')

    await inputs[0]?.setValue('如何退款')
    await inputs[2]?.setValue('怎么退款？')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(createSuggestedQuestion).toHaveBeenCalledWith({
      label: '如何退款',
      question: '怎么退款？',
      icon: undefined,
      sortOrder: undefined,
    })
    expect(wrapper.text()).toContain('推荐问题《如何退款》已创建')
    expect(wrapper.text()).toContain('2 条')
    expect(wrapper.text().indexOf('如何退款')).toBeLessThan(wrapper.text().indexOf('产品保修期'))
    expect((inputs[0]!.element as HTMLInputElement).value).toBe('')
  })

  it('新建时带上图标名', async () => {
    const wrapper = await mountPanel()
    const inputs = wrapper.findAll('form input')

    await inputs[0]?.setValue('如何退款')
    await inputs[1]?.setValue('help-circle')
    await inputs[2]?.setValue('怎么退款？')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(createSuggestedQuestion).toHaveBeenCalledWith({
      label: '如何退款',
      question: '怎么退款？',
      icon: 'help-circle',
      sortOrder: undefined,
    })
    expect(wrapper.text()).toContain('推荐问题《如何退款》已创建')
  })

  it('新建失败时展示错误且不追加列表', async () => {
    vi.mocked(createSuggestedQuestion).mockRejectedValue(new Error('标签重复'))
    const wrapper = await mountPanel()

    await wrapper.findAll('form input')[0]?.setValue('重复')
    await wrapper.findAll('form input')[2]?.setValue('内容')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(wrapper.text()).toContain('标签重复')
    expect(wrapper.text()).toContain('1 条')
  })

  it('编辑时提交全部字段', async () => {
    const wrapper = await mountPanel()

    await button(wrapper, '编辑')?.trigger('click')
    const inputs = wrapper.findAll('li input')
    expect(inputs).toHaveLength(4)

    await inputs[0]?.setValue('新标签')
    await inputs[3]?.setValue('5')
    await button(wrapper, '保存')?.trigger('click')
    await flushPromises()

    expect(updateSuggestedQuestion).toHaveBeenCalledWith('q-1', {
      label: '新标签',
      question: '产品保修期是多久？',
      icon: 'shield-check',
      sortOrder: 5,
    })
    expect(wrapper.text()).toContain('推荐问题《新标签》已更新')
  })

  it('隐藏与展示会切换 enabled', async () => {
    const wrapper = await mountPanel()

    await button(wrapper, '隐藏')?.trigger('click')
    await flushPromises()

    expect(updateSuggestedQuestion).toHaveBeenCalledWith('q-1', { enabled: false })
  })

  it('切换状态失败时展示错误', async () => {
    vi.mocked(updateSuggestedQuestion).mockRejectedValue(new Error('操作失败：无权限'))
    const wrapper = await mountPanel()

    await button(wrapper, '隐藏')?.trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('操作失败：无权限')
  })

  it('确认删除后从列表移除', async () => {
    const wrapper = await mountPanel()

    await button(wrapper, '删除')?.trigger('click')
    await flushPromises()

    expect(deleteSuggestedQuestion).toHaveBeenCalledWith('q-1')
    expect(wrapper.text()).toContain('推荐问题《产品保修期》已删除')
    expect(wrapper.text()).toContain('0 条')
  })

  it('取消确认时不删除', async () => {
    vi.stubGlobal('confirm', vi.fn(() => false))
    const wrapper = await mountPanel()

    await button(wrapper, '删除')?.trigger('click')
    await flushPromises()

    expect(deleteSuggestedQuestion).not.toHaveBeenCalled()
  })

  it('刷新按钮会重新拉取列表', async () => {
    const wrapper = await mountPanel()

    await button(wrapper, '刷新')?.trigger('click')
    await flushPromises()

    expect(listSuggestedQuestions).toHaveBeenCalledTimes(2)
  })
})
