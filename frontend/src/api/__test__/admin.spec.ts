import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('../http', () => ({
  del: vi.fn(),
  getJson: vi.fn(),
  patchJson: vi.fn(),
  postForm: vi.fn(),
  postJson: vi.fn(),
  putJson: vi.fn(),
}))

import { del, getJson, patchJson, postForm, postJson, putJson } from '../http'
import * as admin from '../admin'
import type { KnowledgeBaseInput, SuggestedQuestionInput } from '../admin'

const http = { del, getJson, patchJson, postForm, postJson, putJson }
type Method = keyof typeof http

interface Case {
  name: string
  invoke: () => Promise<unknown>
  method: Method
  path: string
  body?: unknown
}

/** 用带空格和斜杠的 id 验证所有 URL 模板都做了 encodeURIComponent */
const ID = 'kb a/b'
const EID = 'kb%20a%2Fb'

const KB_INPUT: KnowledgeBaseInput = { name: '新库', description: '说明' }
const QUESTION_INPUT: SuggestedQuestionInput = { label: '保修期', question: '保修多久？' }

const CASES: Case[] = [
  {
    name: 'listChunkStrategies',
    invoke: () => admin.listChunkStrategies(),
    method: 'getJson',
    path: '/admin/chunk-strategies',
  },
  {
    name: 'listKnowledgeBases',
    invoke: () => admin.listKnowledgeBases(),
    method: 'getJson',
    path: '/admin/kbs',
  },
  {
    name: 'createKnowledgeBase',
    invoke: () => admin.createKnowledgeBase(KB_INPUT),
    method: 'postJson',
    path: '/admin/kbs',
    body: KB_INPUT,
  },
  {
    name: 'updateKnowledgeBase',
    invoke: () => admin.updateKnowledgeBase(ID, { name: '改名' }),
    method: 'patchJson',
    path: `/admin/kbs/${EID}`,
    body: { name: '改名' },
  },
  {
    name: 'deleteKnowledgeBase',
    invoke: () => admin.deleteKnowledgeBase(ID),
    method: 'del',
    path: `/admin/kbs/${EID}`,
  },
  {
    name: 'listDocuments',
    invoke: () => admin.listDocuments(ID),
    method: 'getJson',
    path: `/admin/kbs/${EID}/documents`,
  },
  {
    name: 'deleteDocument',
    invoke: () => admin.deleteDocument(ID, 'd 1'),
    method: 'del',
    path: `/admin/kbs/${EID}/documents/d%201`,
  },
  {
    name: 'clearDocuments',
    invoke: () => admin.clearDocuments(ID),
    method: 'del',
    path: `/admin/kbs/${EID}/documents`,
  },
  {
    name: 'listSuggestedQuestions',
    invoke: () => admin.listSuggestedQuestions(),
    method: 'getJson',
    path: '/admin/suggested-questions',
  },
  {
    name: 'createSuggestedQuestion',
    invoke: () => admin.createSuggestedQuestion(QUESTION_INPUT),
    method: 'postJson',
    path: '/admin/suggested-questions',
    body: QUESTION_INPUT,
  },
  {
    name: 'updateSuggestedQuestion',
    invoke: () => admin.updateSuggestedQuestion(ID, { enabled: false }),
    method: 'patchJson',
    path: `/admin/suggested-questions/${EID}`,
    body: { enabled: false },
  },
  {
    name: 'deleteSuggestedQuestion',
    invoke: () => admin.deleteSuggestedQuestion(ID),
    method: 'del',
    path: `/admin/suggested-questions/${EID}`,
  },
  {
    name: 'listUsers',
    invoke: () => admin.listUsers(),
    method: 'getJson',
    path: '/admin/users',
  },
  {
    name: 'setUserEnabled',
    invoke: () => admin.setUserEnabled(ID, false),
    method: 'putJson',
    path: `/admin/users/${EID}/enabled`,
    body: { enabled: false },
  },
  {
    name: 'assignUserRoles',
    invoke: () => admin.assignUserRoles(ID, ['ADMIN', 'USER']),
    method: 'putJson',
    path: `/admin/users/${EID}/roles`,
    body: { roles: ['ADMIN', 'USER'] },
  },
  {
    name: 'listRoles',
    invoke: () => admin.listRoles(),
    method: 'getJson',
    path: '/admin/roles',
  },
  {
    name: 'createRole',
    invoke: () => admin.createRole({ code: 'EDITOR', name: '编辑' }),
    method: 'postJson',
    path: '/admin/roles',
    body: { code: 'EDITOR', name: '编辑' },
  },
  {
    name: 'updateRole',
    invoke: () => admin.updateRole(ID, { name: '新名称' }),
    method: 'putJson',
    path: `/admin/roles/${EID}`,
    body: { name: '新名称' },
  },
  {
    name: 'deleteRole',
    invoke: () => admin.deleteRole(ID),
    method: 'del',
    path: `/admin/roles/${EID}`,
  },
]

describe('api/admin', () => {
  beforeEach(() => {
    vi.mocked(del).mockReset()
    vi.mocked(getJson).mockReset()
    vi.mocked(patchJson).mockReset()
    vi.mocked(postForm).mockReset()
    vi.mocked(postJson).mockReset()
    vi.mocked(putJson).mockReset()
  })

  for (const testCase of CASES) {
    it(`${testCase.name} 走 ${testCase.method} 请求 ${testCase.path}`, async () => {
      await testCase.invoke()

      const spy = http[testCase.method]
      expect(spy).toHaveBeenCalledTimes(1)
      if (testCase.body === undefined) {
        expect(spy).toHaveBeenCalledWith(testCase.path)
      } else {
        expect(spy).toHaveBeenCalledWith(testCase.path, testCase.body)
      }
    })
  }

  it('uploadDocument 把文件放进 FormData 且不带 Content-Type', async () => {
    const file = new File(['%PDF'], 'manual.pdf', { type: 'application/pdf' })

    await admin.uploadDocument(ID, file)

    expect(postForm).toHaveBeenCalledTimes(1)
    const call = vi.mocked(postForm).mock.calls[0] as unknown as [string, FormData]
    expect(call[0]).toBe(`/admin/kbs/${EID}/documents`)
    expect(call[1].get('file')).toBe(file)
  })

  it('读接口把后端数据原样返回', async () => {
    vi.mocked(getJson).mockResolvedValue([{ id: 'kb-1' }] as never)

    await expect(admin.listKnowledgeBases()).resolves.toEqual([{ id: 'kb-1' }])
  })

  it('写接口把后端数据原样返回', async () => {
    vi.mocked(patchJson).mockResolvedValue({ id: 'q-1', label: '保修期' } as never)

    await expect(admin.updateSuggestedQuestion('q-1', { enabled: true })).resolves.toEqual({
      id: 'q-1',
      label: '保修期',
    })
  })

  it('删除接口错误会向上抛出', async () => {
    vi.mocked(del).mockRejectedValue(new Error('知识库不存在'))

    await expect(admin.deleteKnowledgeBase('kb-1')).rejects.toThrow('知识库不存在')
  })
})
