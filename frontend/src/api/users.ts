import { getJson, postJson } from './http'

export interface UserProfile {
  id: string
  username: string
  nickname: string
  enabled: boolean
  createdAt: string
  updatedAt: string
}

export function login(username: string, password: string): Promise<UserProfile> {
  return postJson<UserProfile>('/users/login', { username, password })
}

export function register(username: string, password: string, nickname?: string): Promise<UserProfile> {
  return postJson<UserProfile>('/users/register', { username, password, nickname })
}

export function getUser(id: string): Promise<UserProfile> {
  return getJson<UserProfile>(`/users/${encodeURIComponent(id)}`)
}
