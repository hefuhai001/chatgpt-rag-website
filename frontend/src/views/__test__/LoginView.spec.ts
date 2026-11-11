import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'

const mocks = vi.hoisted(() => ({ replace: vi.fn() }))

vi.mock('vue-router', () => ({
  useRouter: () => ({ replace: mocks.replace }),
  useRoute: () => ({ query: {} }),
}))

vi.mock('@/api/users', () => ({
  login: vi.fn(),
  register: vi.fn(),
  getMe: vi.fn(),
  logout: vi.fn(),
}))

import { login as loginApi, register as registerApi, type UserProfile } from '@/api/users'
import LoginView from '../LoginView.vue'

const ALICE: UserProfile = {
  id: 'u-1',
  username: 'alice',
  nickname: '爱丽丝',
  enabled: true,
  createdAt: '2026-11-08T22:57:55.360+08:00',
  updatedAt: '2026-11-08T22:57:55.360+08:00',
}

const ALICE_AUTH = { token: 'token-u-1', user: ALICE }

function mountView() {
  const pinia = createPinia()
  setActivePinia(pinia)
  return mount(LoginView, {
    global: { plugins: [pinia], directives: { icon: {} } },
  })
}

describe('LoginView', () => {
  beforeEach(() => {
    localStorage.clear()
    mocks.replace.mockReset()
    vi.mocked(loginApi).mockReset()
    vi.mocked(registerApi).mockReset()
  })

  it('空用户名密码提交时给出校验提示且不请求接口', async () => {
    const wrapper = mountView()

    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(wrapper.text()).toContain('请输入用户名和密码')
    expect(loginApi).not.toHaveBeenCalled()
  })

  it('登录成功后跳转到聊天页', async () => {
    vi.mocked(loginApi).mockResolvedValue(ALICE_AUTH)
    const wrapper = mountView()
    const inputs = wrapper.findAll('input')

    await inputs[0]!.setValue('alice')
    await inputs[1]!.setValue('123456')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(loginApi).toHaveBeenCalledWith('alice', '123456')
    expect(mocks.replace).toHaveBeenCalledWith('/chat')
  })

  it('登录失败时展示后端返回的错误信息', async () => {
    vi.mocked(loginApi).mockRejectedValue(new Error('用户名或密码错误'))
    const wrapper = mountView()
    const inputs = wrapper.findAll('input')

    await inputs[0]!.setValue('alice')
    await inputs[1]!.setValue('wrong-password')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(wrapper.text()).toContain('用户名或密码错误')
    expect(mocks.replace).not.toHaveBeenCalled()
  })

  it('注册模式展示昵称输入框并校验密码长度', async () => {
    const wrapper = mountView()

    await wrapper.findAll('button')[1]!.trigger('click')
    expect(wrapper.findAll('input')).toHaveLength(3)

    const inputs = wrapper.findAll('input')
    await inputs[0]!.setValue('bob')
    await inputs[1]!.setValue('123')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(wrapper.text()).toContain('密码长度不能少于 6 位')
    expect(registerApi).not.toHaveBeenCalled()
  })

  it('注册成功会带上昵称并进入聊天页', async () => {
    vi.mocked(registerApi).mockResolvedValue({
      token: 'token-bob',
      user: { ...ALICE, username: 'bob' },
    })
    const wrapper = mountView()

    await wrapper.findAll('button')[1]!.trigger('click')
    const inputs = wrapper.findAll('input')
    await inputs[0]!.setValue('bob')
    await inputs[1]!.setValue('123456')
    await inputs[2]!.setValue('鲍勃')
    await wrapper.find('form').trigger('submit')
    await flushPromises()

    expect(registerApi).toHaveBeenCalledWith('bob', '123456', '鲍勃')
    expect(mocks.replace).toHaveBeenCalledWith('/chat')
  })
})
