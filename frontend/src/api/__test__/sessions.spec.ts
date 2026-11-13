import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('../http', () => ({
  del: vi.fn(),
  getJson: vi.fn(),
  postJson: vi.fn(),
}))

import { del, getJson, postJson } from '../http'
import { createSession, deleteSession, listMessages, listSessions } from '../sessions'

describe('api/sessions', () => {
  beforeEach(() => {
    vi.mocked(del).mockReset()
    vi.mocked(getJson).mockReset()
    vi.mocked(postJson).mockReset()
  })

  it('listSessions 请求会话列表', async () => {
    await listSessions()

    expect(getJson).toHaveBeenCalledWith('/sessions')
  })

  it('createSession 不传标题时 body 里 title 为 undefined', async () => {
    await createSession()

    expect(postJson).toHaveBeenCalledWith('/sessions', { title: undefined })
  })

  it('createSession 带上自定义标题', async () => {
    await createSession('退款咨询')

    expect(postJson).toHaveBeenCalledWith('/sessions', { title: '退款咨询' })
  })

  it('listMessages 对 sessionId 做 URL 编码', async () => {
    await listMessages('s a/b')

    expect(getJson).toHaveBeenCalledWith('/sessions/s%20a%2Fb/messages')
  })

  it('deleteSession 对 sessionId 做 URL 编码', async () => {
    await deleteSession('s a/b')

    expect(del).toHaveBeenCalledWith('/sessions/s%20a%2Fb')
  })

  it('接口数据与错误都原样透传', async () => {
    vi.mocked(getJson).mockResolvedValueOnce([{ id: 's-1' }] as never)
    await expect(listSessions()).resolves.toEqual([{ id: 's-1' }])

    vi.mocked(postJson).mockRejectedValueOnce(new Error('标题过长'))
    await expect(createSession('很长')).rejects.toThrow('标题过长')
  })
})
