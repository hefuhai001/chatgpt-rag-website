import { del, getJson, postForm, postJson, putJson } from './http'
import type { DocumentMeta } from './rag'

/** 后台角色 */
export interface RoleInfo {
  id: string
  code: string
  name: string
  description: string
  builtIn: boolean
  userCount: number
  createdAt: string
}

/** 后台用户（含已授予的角色编码） */
export interface AdminUser {
  id: string
  username: string
  nickname: string
  enabled: boolean
  roles: string[]
  createdAt: string
  updatedAt: string
}

// ---------------- 知识库文档（/api/admin/documents） ----------------

export function listDocuments(): Promise<DocumentMeta[]> {
  return getJson<DocumentMeta[]>('/admin/documents')
}

export function uploadDocument(file: File): Promise<DocumentMeta> {
  const form = new FormData()
  form.append('file', file)
  return postForm<DocumentMeta>('/admin/documents', form)
}

export function deleteDocument(id: string): Promise<void> {
  return del(`/admin/documents/${encodeURIComponent(id)}`)
}

export function clearDocuments(): Promise<void> {
  return del('/admin/documents')
}

// ---------------- 用户管理（/api/admin/users） ----------------

export function listUsers(): Promise<AdminUser[]> {
  return getJson<AdminUser[]>('/admin/users')
}

export function setUserEnabled(id: string, enabled: boolean): Promise<AdminUser> {
  return putJson<AdminUser>(`/admin/users/${encodeURIComponent(id)}/enabled`, { enabled })
}

export function assignUserRoles(id: string, roles: string[]): Promise<AdminUser> {
  return putJson<AdminUser>(`/admin/users/${encodeURIComponent(id)}/roles`, { roles })
}

// ---------------- 角色管理（/api/admin/roles） ----------------

export function listRoles(): Promise<RoleInfo[]> {
  return getJson<RoleInfo[]>('/admin/roles')
}

export function createRole(input: {
  code: string
  name: string
  description?: string
}): Promise<RoleInfo> {
  return postJson<RoleInfo>('/admin/roles', input)
}

export function updateRole(
  id: string,
  input: { name: string; description?: string },
): Promise<RoleInfo> {
  return putJson<RoleInfo>(`/admin/roles/${encodeURIComponent(id)}`, input)
}

export function deleteRole(id: string): Promise<void> {
  return del(`/admin/roles/${encodeURIComponent(id)}`)
}
