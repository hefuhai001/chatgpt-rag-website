import { beforeEach, describe, expect, it, vi } from 'vitest'

vi.mock('../http', () => ({
  getJson: vi.fn(),
  postJson: vi.fn(),
}))

import { getJson, postJson } from '../http'
import { getMe, login, logout, register } from '../users'

describe('api/users', () => {
  beforeEach(() => {
    vi.mocked(getJson).mockReset()
    vi.mocked(postJson).mockReset()
  })

  it('login 提交用户名与密码', async () => {
    await login('alice', '123456')

    expect(postJson).toHaveBeenCalledWith('/users/login', { username: 'alice', password: '123456' })
  })

  it('register 不传昵称时保留 undefined 字段', async () => {
    await register('bob', '123456')

    expect(postJson).toHaveBeenCalledWith('/users/register', {
      username: 'bob',
      password: '123456',
      nickname: undefined,
    })
  })

  it('register 带上昵称', async () => {
    await register('bob', '123456', '鲍勃')

    expect(postJson).toHaveBeenCalledWith('/users/register', {
      username: 'bob',
      password: '123456',
      nickname: '鲍勃',
    })
  })

  it('getMe 请求当前用户', async () => {
    await getMe()

    expect(getJson).toHaveBeenCalledWith('/users/me')
  })

  it('logout 提交空 body 让服务端撤销令牌', async () => {
    await logout()

    expect(postJson).toHaveBeenCalledWith('/users/logout', {})
  })

  it('登录结果透传给 store 使用', async () => {
    const result = { token: 't-1', user: { id: 'u-1' } }
    vi.mocked(postJson).mockResolvedValue(result as never)

    await expect(login('alice', '123456')).resolves.toEqual(result)
  })

  it('登录失败时透传后端错误', async () => {
    vi.mocked(postJson).mockRejectedValue(new Error('用户名或密码错误'))

    await expect(login('alice', 'wrong')).rejects.toThrow('用户名或密码错误')
  })
})
