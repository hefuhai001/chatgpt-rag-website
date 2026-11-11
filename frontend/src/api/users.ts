import { getJson, postJson } from './http'

export interface UserProfile {
  id: string
  username: string
  nickname: string
  enabled: boolean
  createdAt: string
  updatedAt: string
  /** 角色编码列表，如 ['ADMIN']；旧缓存可能没有该字段 */
  roles?: string[]
}

/** 登录 / 注册的返回：令牌 + 用户信息 */
export interface AuthResult {
  token: string
  user: UserProfile
}

export function login(username: string, password: string): Promise<AuthResult> {
  return postJson<AuthResult>('/users/login', { username, password })
}

export function register(
  username: string,
  password: string,
  nickname?: string,
): Promise<AuthResult> {
  return postJson<AuthResult>('/users/register', { username, password, nickname })
}

/** 当前登录用户（身份由请求头令牌决定） */
export function getMe(): Promise<UserProfile> {
  return getJson<UserProfile>('/users/me')
}

/** 退出登录：让服务端令牌立即失效 */
export function logout(): Promise<{ message: string }> {
  return postJson<{ message: string }>('/users/logout', {})
}
