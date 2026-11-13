import { del, getJson, patchJson, postForm, postJson, putJson } from './http'
import type { DocumentMeta, KnowledgeBase, SuggestedQuestion } from './rag'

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

// ---------------- 知识库（/api/admin/kbs） ----------------

export interface KnowledgeBaseInput {
  name: string
  description?: string
  /** 分块策略：fixed / paragraph / semantic；空串表示跟随全局配置 */
  chunkStrategy?: string
}

/** 分块策略元数据（后台知识库表单用） */
export interface ChunkStrategyInfo {
  code: string
  label: string
  description: string
}

export interface ChunkStrategyOptions {
  /** 全局默认策略，知识库未配置时生效 */
  global: string
  strategies: ChunkStrategyInfo[]
}

export function listChunkStrategies(): Promise<ChunkStrategyOptions> {
  return getJson<ChunkStrategyOptions>('/admin/chunk-strategies')
}

export function listKnowledgeBases(): Promise<KnowledgeBase[]> {
  return getJson<KnowledgeBase[]>('/admin/kbs')
}

export function createKnowledgeBase(input: KnowledgeBaseInput): Promise<KnowledgeBase> {
  return postJson<KnowledgeBase>('/admin/kbs', input)
}

export function updateKnowledgeBase(
  kbId: string,
  input: KnowledgeBaseInput,
): Promise<KnowledgeBase> {
  return patchJson<KnowledgeBase>(`/admin/kbs/${encodeURIComponent(kbId)}`, input)
}

/** 删除知识库：后端会同时 dropCollection，不可恢复 */
export function deleteKnowledgeBase(kbId: string): Promise<void> {
  return del(`/admin/kbs/${encodeURIComponent(kbId)}`)
}

// ---------------- 知识库文档（/api/admin/kbs/{kbId}/documents） ----------------

export function listDocuments(kbId: string): Promise<DocumentMeta[]> {
  return getJson<DocumentMeta[]>(`/admin/kbs/${encodeURIComponent(kbId)}/documents`)
}

export function uploadDocument(kbId: string, file: File): Promise<DocumentMeta> {
  const form = new FormData()
  form.append('file', file)
  return postForm<DocumentMeta>(`/admin/kbs/${encodeURIComponent(kbId)}/documents`, form)
}

export function deleteDocument(kbId: string, id: string): Promise<void> {
  return del(`/admin/kbs/${encodeURIComponent(kbId)}/documents/${encodeURIComponent(id)}`)
}

export function clearDocuments(kbId: string): Promise<void> {
  return del(`/admin/kbs/${encodeURIComponent(kbId)}/documents`)
}

// ---------------- 推荐问题（/api/admin/suggested-questions） ----------------

export interface SuggestedQuestionInput {
  label: string
  question: string
  icon?: string
  sortOrder?: number
}

/** 全部推荐问题（含已隐藏的） */
export function listSuggestedQuestions(): Promise<SuggestedQuestion[]> {
  return getJson<SuggestedQuestion[]>('/admin/suggested-questions')
}

export function createSuggestedQuestion(
  input: SuggestedQuestionInput,
): Promise<SuggestedQuestion> {
  return postJson<SuggestedQuestion>('/admin/suggested-questions', input)
}

/** 局部更新：只传需要改的字段；enabled=false 即前台隐藏 */
export function updateSuggestedQuestion(
  id: string,
  input: Partial<SuggestedQuestionInput> & { enabled?: boolean },
): Promise<SuggestedQuestion> {
  return patchJson<SuggestedQuestion>(`/admin/suggested-questions/${encodeURIComponent(id)}`, input)
}

export function deleteSuggestedQuestion(id: string): Promise<void> {
  return del(`/admin/suggested-questions/${encodeURIComponent(id)}`)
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
