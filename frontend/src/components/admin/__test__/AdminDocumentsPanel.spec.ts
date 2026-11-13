import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount, type VueWrapper } from '@vue/test-utils'

const storeLoad = vi.hoisted(() => vi.fn())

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

vi.mock('@/stores/documents', () => ({ useDocumentsStore: () => ({ load: storeLoad }) }))

vi.mock('@/components/ConfirmDialog.vue', () => ({
  default: {
    name: 'ConfirmDialogStub',
    props: ['open', 'title', 'description', 'confirmText'],
    emits: ['confirm', 'cancel'],
    template: `<div v-if="open" class="confirm-stub">
      <span class="stub-title">{{ title }}</span>
      <span class="stub-description">{{ description }}</span>
      <button class="stub-confirm" @click="$emit('confirm')">{{ confirmText }}</button>
      <button class="stub-cancel" @click="$emit('cancel')">取消</button>
    </div>`,
  },
}))

import {
  clearDocuments,
  createKnowledgeBase,
  deleteDocument,
  deleteKnowledgeBase,
  listChunkStrategies,
  listDocuments,
  listKnowledgeBases,
  updateKnowledgeBase,
  uploadDocument,
} from '@/api/admin'
import type { DocumentMeta, KnowledgeBase } from '@/api/rag'
import AdminDocumentsPanel from '../AdminDocumentsPanel.vue'

const KB: KnowledgeBase = {
  id: 'kb-1',
  name: '默认知识库',
  collectionName: 'pdf_rag_collection',
  embeddingModel: 'text-embedding-v4',
  vectorDim: 1024,
  description: '默认说明',
  docCount: 1,
  chunkStrategy: '',
  createdAt: '',
}

const KB2: KnowledgeBase = { ...KB, id: 'kb-2', name: '产品手册' }

const DOC: DocumentMeta = {
  id: 'd-1',
  kbId: 'kb-1',
  fileName: 'manual.pdf',
  chunkCount: 36,
  sizeBytes: 512,
  uploadedAt: '2026-11-08T12:00:00.000Z',
}

function button(wrapper: VueWrapper, label: string) {
  return wrapper.findAll('button').find((item) => item.text().trim() === label)
}

async function mountPanel() {
  const wrapper = mount(AdminDocumentsPanel, {
    attachTo: document.body,
    global: { directives: { icon: {} } },
  })
  await flushPromises()
  await flushPromises()
  return wrapper
}

function pdfFile(name = 'manual.pdf') {
  return new File(['%PDF'], name, { type: 'application/pdf' })
}

describe('AdminDocumentsPanel', () => {
  beforeEach(() => {
    document.body.innerHTML = ''
    vi.stubGlobal('prompt', vi.fn(() => '新名称'))
    storeLoad.mockReset().mockResolvedValue(undefined)
    vi.mocked(listKnowledgeBases).mockReset().mockResolvedValue([KB, KB2])
    vi.mocked(listDocuments).mockReset().mockResolvedValue([DOC])
    vi.mocked(listChunkStrategies).mockReset().mockResolvedValue({
      global: 'fixed',
      strategies: [
        { code: 'fixed', label: '固定长度', description: '' },
        { code: 'paragraph', label: '按段落', description: '' },
      ],
    })
    vi.mocked(createKnowledgeBase).mockReset().mockResolvedValue({ ...KB, id: 'kb-3', name: '新建库' })
    vi.mocked(updateKnowledgeBase).mockReset().mockResolvedValue(KB)
    vi.mocked(deleteKnowledgeBase).mockReset().mockResolvedValue(undefined)
    vi.mocked(uploadDocument).mockReset().mockResolvedValue(DOC)
    vi.mocked(deleteDocument).mockReset().mockResolvedValue(undefined)
    vi.mocked(clearDocuments).mockReset().mockResolvedValue(undefined)
  })

  it('加载后展示知识库、当前库信息与文档列表', async () => {
    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('2 个')
    expect(wrapper.text()).toContain('默认知识库')
    expect(wrapper.text()).toContain('集合 pdf_rag_collection')
    expect(wrapper.text()).toContain('1024 维')
    expect(wrapper.text()).toContain('1 篇 · 36 分块')
    expect(wrapper.text()).toContain('manual.pdf')
    expect(wrapper.text()).toContain('512 B')
    expect(wrapper.text()).toContain('2026-11-08')
    expect(wrapper.text()).toContain('跟随全局（fixed）')
    expect(storeLoad).toHaveBeenCalled()
    expect(listDocuments).toHaveBeenCalledWith('kb-1')
  })

  it('文件大小按 B / KB / MB 分级展示', async () => {
    vi.mocked(listDocuments).mockResolvedValue([
      { ...DOC, id: 'd-1', sizeBytes: 1536 },
      { ...DOC, id: 'd-2', sizeBytes: 2 * 1024 * 1024 },
      { ...DOC, id: 'd-3', sizeBytes: 0 },
    ])

    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('1.5 KB')
    expect(wrapper.text()).toContain('2.0 MB')
    expect(wrapper.text()).toContain('0 B')
    expect(wrapper.text()).toContain('3 篇')
  })

  it('无效上传时间原样展示', async () => {
    vi.mocked(listDocuments).mockResolvedValue([{ ...DOC, uploadedAt: 'not-a-date' }])

    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('not-a-date')
  })

  it('没有文档时显示空状态', async () => {
    vi.mocked(listDocuments).mockResolvedValue([])

    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('这个知识库还是空的')
  })

  it('知识库加载失败时展示错误', async () => {
    vi.mocked(listKnowledgeBases).mockRejectedValue(new Error('Milvus 不可用'))

    const wrapper = await mountPanel()

    expect(wrapper.text()).toContain('Milvus 不可用')
  })

  it('切换知识库会重新拉取该库文档', async () => {
    const wrapper = await mountPanel()

    const target = wrapper.findAll('li button').find((item) => item.text().includes('产品手册'))
    await target?.trigger('click')
    await flushPromises()

    expect(listDocuments).toHaveBeenLastCalledWith('kb-2')
  })

  it('新建知识库会提交名称并刷新列表', async () => {
    const wrapper = await mountPanel()
    const input = wrapper.find('input[placeholder^="新知识库名称"]')

    await input.setValue('新建库')
    await button(wrapper, '新建')?.trigger('click')
    await flushPromises()

    expect(createKnowledgeBase).toHaveBeenCalledWith({
      name: '新建库',
      chunkStrategy: undefined,
    })
    expect(wrapper.text()).toContain('知识库「新建库」已创建')
    expect(listKnowledgeBases).toHaveBeenCalledTimes(2)
  })

  it('空名称不会创建知识库', async () => {
    const wrapper = await mountPanel()
    const createButton = button(wrapper, '新建')

    expect(createButton?.attributes('disabled')).toBeDefined()
    await createButton?.trigger('click')

    expect(createKnowledgeBase).not.toHaveBeenCalled()
  })

  it('重命名会带上原描述调用更新接口', async () => {
    const wrapper = await mountPanel()

    await wrapper.find('[title="重命名"]').trigger('click')
    await flushPromises()

    expect(updateKnowledgeBase).toHaveBeenCalledWith('kb-1', {
      name: '新名称',
      description: '默认说明',
    })
    expect(wrapper.text()).toContain('已重命名')
  })

  it('取消重命名时不调用接口', async () => {
    vi.stubGlobal('prompt', vi.fn(() => null))
    const wrapper = await mountPanel()

    await wrapper.find('[title="重命名"]').trigger('click')
    await flushPromises()

    expect(updateKnowledgeBase).not.toHaveBeenCalled()
  })

  it('删除知识库需要二次确认', async () => {
    const wrapper = await mountPanel()

    await wrapper.find('[title="删除知识库"]').trigger('click')
    await flushPromises()

    expect(wrapper.find('.confirm-stub').exists()).toBe(true)
    expect(wrapper.find('.stub-title').text()).toContain('确定删除知识库')
    expect(deleteKnowledgeBase).not.toHaveBeenCalled()

    await wrapper.find('.stub-cancel').trigger('click')
    await flushPromises()
    expect(deleteKnowledgeBase).not.toHaveBeenCalled()
  })

  it('确认删除知识库后调用接口并刷新', async () => {
    const wrapper = await mountPanel()

    await wrapper.find('[title="删除知识库"]').trigger('click')
    await wrapper.find('.stub-confirm').trigger('click')
    await flushPromises()

    expect(deleteKnowledgeBase).toHaveBeenCalledWith('kb-1')
    expect(wrapper.text()).toContain('知识库「默认知识库」已删除')
  })

  it('只剩一个知识库时禁用删除，且逻辑上有兜底提示', async () => {
    vi.mocked(listKnowledgeBases).mockResolvedValue([KB])
    const wrapper = await mountPanel()
    const deleteButton = wrapper.find('[title="删除知识库"]')

    expect(deleteButton.attributes('disabled')).toBeDefined()
    // 绕过按钮的 disabled 约束，验证处理函数内部的兜底分支
    deleteButton.element.removeAttribute('disabled')
    await deleteButton.trigger('click')
    await flushPromises()

    expect(wrapper.text()).toContain('至少保留一个知识库')
    expect(deleteKnowledgeBase).not.toHaveBeenCalled()
  })

  it('切换分块策略会提交变更', async () => {
    const wrapper = await mountPanel()
    const selects = wrapper.findAll('select')

    await selects[1]?.setValue('paragraph')
    await flushPromises()

    expect(updateKnowledgeBase).toHaveBeenCalledWith('kb-1', {
      name: '默认知识库',
      description: '默认说明',
      chunkStrategy: 'paragraph',
    })
    expect(wrapper.text()).toContain('分块策略已切换为 按段落')
  })

  it('选择非 PDF 文件时拒绝上传', async () => {
    const wrapper = await mountPanel()
    const input = wrapper.find('input[type="file"]')
    Object.defineProperty(input.element, 'files', { configurable: true, value: [pdfFile('note.txt')] })

    await input.trigger('change')
    await flushPromises()

    expect(wrapper.text()).toContain('仅支持 PDF 文件')
    expect(uploadDocument).not.toHaveBeenCalled()
  })

  it('选择 PDF 文件后上传到当前知识库', async () => {
    const wrapper = await mountPanel()
    const input = wrapper.find('input[type="file"]')
    const file = pdfFile()
    Object.defineProperty(input.element, 'files', { configurable: true, value: [file] })

    await input.trigger('change')
    await flushPromises()

    expect(uploadDocument).toHaveBeenCalledWith('kb-1', file)
    expect(wrapper.text()).toContain('已入库，共 36 个分块')
  })

  it('拖拽 PDF 也能上传', async () => {
    const wrapper = await mountPanel()
    const file = pdfFile('dropped.pdf')

    await wrapper.find('[class*="border-dashed"]').trigger('drop', {
      dataTransfer: { files: [file] },
    })
    await flushPromises()

    expect(uploadDocument).toHaveBeenCalledWith('kb-1', file)
  })

  it('删除文档需要二次确认', async () => {
    const wrapper = await mountPanel()
    const docDelete = wrapper.findAll('section')[2]?.findAll('li button')[0]

    await docDelete?.trigger('click')
    await flushPromises()
    expect(deleteDocument).not.toHaveBeenCalled()

    await wrapper.find('.stub-confirm').trigger('click')
    await flushPromises()

    expect(deleteDocument).toHaveBeenCalledWith('kb-1', 'd-1')
    expect(wrapper.text()).toContain('已删除《manual.pdf》')
  })

  it('清空本库需要二次确认', async () => {
    const wrapper = await mountPanel()

    await button(wrapper, '清空本库')?.trigger('click')
    await flushPromises()
    expect(clearDocuments).not.toHaveBeenCalled()

    await wrapper.find('.stub-confirm').trigger('click')
    await flushPromises()

    expect(clearDocuments).toHaveBeenCalledWith('kb-1')
    expect(wrapper.text()).toContain('知识库已清空')
  })

  it('上传失败时展示错误', async () => {
    vi.mocked(uploadDocument).mockRejectedValue(new Error('解析失败'))
    const wrapper = await mountPanel()
    const input = wrapper.find('input[type="file"]')
    Object.defineProperty(input.element, 'files', { configurable: true, value: [pdfFile()] })

    await input.trigger('change')
    await flushPromises()

    expect(wrapper.text()).toContain('解析失败')
  })
})
