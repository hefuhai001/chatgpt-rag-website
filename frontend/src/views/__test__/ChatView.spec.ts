import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'

const state = vi.hoisted(() => ({
  chat: {
    messages: [] as Array<{
      id: number
      role: string
      text: string
      loading?: boolean
      streaming?: boolean
      refs?: Array<{ source: string; score: number; text: string }>
    }>,
    sending: false,
    sessionId: null as string | null,
    revision: 0,
    selectedKbIds: [] as string[],
    send: vi.fn(async (_question: string) => undefined),
    stop: vi.fn(),
    toggleKb: vi.fn(),
  },
  documents: {
    knowledgeBases: [] as Array<{
      id: string
      name: string
      docCount: number
      embeddingModel: string
    }>,
  },
}))

vi.mock('@/stores/chat', () => ({ useChatStore: () => state.chat }))
vi.mock('@/stores/documents', () => ({ useDocumentsStore: () => state.documents }))
vi.mock('@/api/rag', () => ({ listSuggestedQuestions: vi.fn() }))

import { listSuggestedQuestions, type SuggestedQuestion } from '@/api/rag'
import ChatView from '../ChatView.vue'

const QUICKS: SuggestedQuestion[] = [
  {
    id: 'q-1',
    label: '产品保修期',
    question: '产品保修期是多久？',
    icon: 'shield-check',
    sortOrder: 1,
    enabled: true,
    createdAt: '',
  },
]

async function mountView() {
  const wrapper = mount(ChatView, { global: { directives: { icon: {} } } })
  await flushPromises()
  return wrapper
}

function buttonWith(wrapper: ReturnType<typeof mount>, text: string) {
  return wrapper.findAll('button').find((item) => item.text().includes(text))
}

describe('ChatView', () => {
  beforeEach(() => {
    state.chat.messages = []
    state.chat.sending = false
    state.chat.sessionId = null
    state.chat.revision = 0
    state.chat.selectedKbIds = []
    state.documents.knowledgeBases = []
    vi.mocked(state.chat.send).mockReset().mockResolvedValue(undefined)
    state.chat.stop.mockReset()
    state.chat.toggleKb.mockReset()
    vi.mocked(listSuggestedQuestions).mockReset().mockResolvedValue(QUICKS)
  })

  it('加载并展示推荐问题', async () => {
    const wrapper = await mountView()

    expect(listSuggestedQuestions).toHaveBeenCalled()
    expect(wrapper.text()).toContain('试试问')
    expect(wrapper.text()).toContain('产品保修期')
  })

  it('推荐问题加载失败时整块隐藏', async () => {
    vi.mocked(listSuggestedQuestions).mockRejectedValue(new Error('服务不可用'))

    const wrapper = await mountView()

    expect(wrapper.text()).not.toContain('试试问')
  })

  it('点击推荐问题直接发送对应问题', async () => {
    const wrapper = await mountView()

    await buttonWith(wrapper, '产品保修期')?.trigger('click')
    await flushPromises()

    expect(state.chat.send).toHaveBeenCalledWith('产品保修期是多久？')
  })

  it('输入框回车会 trim 后发送并清空输入', async () => {
    const wrapper = await mountView()
    const input = wrapper.find('input[type="text"]')

    await input.setValue('  你好  ')
    await input.trigger('keydown.enter')
    await flushPromises()

    expect(state.chat.send).toHaveBeenCalledWith('你好')
    expect((input.element as HTMLInputElement).value).toBe('')
  })

  it('空白输入不会发送请求', async () => {
    const wrapper = await mountView()

    await wrapper.find('input[type="text"]').setValue('   ')
    await wrapper.find('input[type="text"]').trigger('keydown.enter')
    await flushPromises()

    expect(state.chat.send).not.toHaveBeenCalled()
  })

  it('正在回答时不会重复发送', async () => {
    state.chat.sending = true

    const wrapper = await mountView()

    await wrapper.find('input[type="text"]').setValue('再问一次')
    await wrapper.find('input[type="text"]').trigger('keydown.enter')
    await flushPromises()

    expect(state.chat.send).not.toHaveBeenCalled()
  })

  it('点击发送按钮发送输入框内容', async () => {
    const wrapper = await mountView()

    await wrapper.find('input[type="text"]').setValue('怎么退款？')
    await buttonWith(wrapper, '发送')?.trigger('click')
    await flushPromises()

    expect(state.chat.send).toHaveBeenCalledWith('怎么退款？')
  })

  it('回答中显示停止按钮，点击后中断生成', async () => {
    state.chat.sending = true

    const wrapper = await mountView()

    expect(buttonWith(wrapper, '停止')).toBeDefined()
    await buttonWith(wrapper, '停止')?.trigger('click')

    expect(state.chat.stop).toHaveBeenCalled()
  })

  it('渲染用户与机器人消息，机器人内容走 Markdown', async () => {
    state.chat.messages = [
      { id: 1, role: 'user', text: '什么是保修期？' },
      { id: 2, role: 'bot', text: '**一年**保修' },
    ]

    const wrapper = await mountView()

    expect(wrapper.text()).toContain('什么是保修期？')
    expect(wrapper.find('strong').text()).toBe('一年')
    expect(wrapper.find('.md-body-user').exists()).toBe(true)
    expect(wrapper.find('.md-body-bot').exists()).toBe(true)
  })

  it('等待回答的消息显示加载占位而非正文', async () => {
    state.chat.messages = [{ id: 3, role: 'bot', text: '', loading: true }]

    const wrapper = await mountView()

    expect(wrapper.find('.md-body').exists()).toBe(false)
    expect(wrapper.findAll('.animate-bounce')).toHaveLength(3)
  })

  it('引用片段可展开与收起，并展示相似度', async () => {
    state.chat.messages = [
      {
        id: 4,
        role: 'bot',
        text: '答案',
        refs: [{ source: 'manual.pdf', score: 0.9234, text: '保修期为一年' }],
      },
    ]

    const wrapper = await mountView()
    expect(wrapper.text()).not.toContain('保修期为一年')

    await buttonWith(wrapper, '参考 1 个知识片段')?.trigger('click')
    expect(wrapper.text()).toContain('保修期为一年')
    expect(wrapper.text()).toContain('相似度 0.92')
    expect(wrapper.text()).toContain('manual.pdf')

    await buttonWith(wrapper, '参考 1 个知识片段')?.trigger('click')
    expect(wrapper.text()).not.toContain('保修期为一年')
  })

  it('知识库检索范围可切换，未选时标注默认', async () => {
    state.documents.knowledgeBases = [
      { id: 'kb-1', name: '默认知识库', docCount: 2, embeddingModel: 'text-embedding-v4' },
    ]

    const wrapper = await mountView()

    expect(wrapper.text()).toContain('检索范围')
    expect(wrapper.text()).toContain('默认知识库')
    expect(wrapper.text()).toContain('（默认）')

    await buttonWith(wrapper, '默认知识库')?.trigger('click')

    expect(state.chat.toggleKb).toHaveBeenCalledWith('kb-1')
  })

  it('已选知识库时高亮且不再显示默认标记', async () => {
    state.documents.knowledgeBases = [
      { id: 'kb-1', name: '默认知识库', docCount: 2, embeddingModel: 'text-embedding-v4' },
    ]
    state.chat.selectedKbIds = ['kb-1']

    const wrapper = await mountView()

    expect(wrapper.text()).not.toContain('（默认）')
    expect(buttonWith(wrapper, '默认知识库')?.classes()).toContain('bg-primary-50')
  })
})
