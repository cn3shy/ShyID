import { del, get, patch, post, postForm } from './http'
import type {
  AdminApp,
  AdminClient,
  AdminInvite,
  AdminUser,
  AuditItem,
  CreatedInvite,
  DashboardStats,
  PageResponse,
  SettingItem,
} from './types'

export const adminApi = {
  dashboard() {
    return get<DashboardStats>('/api/v1/admin/dashboard')
  },

  users(query: string, page = 1, pageSize = 20) {
    const params = new URLSearchParams({ page: String(page), pageSize: String(pageSize) })
    if (query.trim()) {
      params.set('query', query.trim())
    }
    return get<PageResponse<AdminUser>>(`/api/v1/admin/users?${params}`)
  },

  updateUser(id: string, body: {
    displayName?: string
    email?: string | null
    bio?: string | null
    status?: string
    role?: string
  }) {
    return patch<AdminUser>(`/api/v1/admin/users/${encodeURIComponent(id)}`, body)
  },

  uploadUserAvatar(id: string, file: File) {
    const form = new FormData()
    form.append('file', file)
    return postForm<void>(`/api/v1/admin/users/${encodeURIComponent(id)}/avatar`, form)
  },

  resetPassword(id: string) {
    return post<{ temporaryPassword: string }>(
      `/api/v1/admin/users/${encodeURIComponent(id)}/reset-password`,
    )
  },

  apps() {
    return get<AdminApp[]>('/api/v1/admin/apps')
  },

  createApp(body: {
    id?: string
    name: string
    description?: string | null
    logoUrl?: string | null
    homepageUrl?: string | null
    openLogin?: boolean
  }) {
    return post<AdminApp>('/api/v1/admin/apps', body)
  },

  updateApp(id: string, body: {
    name?: string
    description?: string | null
    logoUrl?: string | null
    homepageUrl?: string | null
    status?: 'ACTIVE' | 'DISABLED'
    openLogin?: boolean
  }) {
    return patch<AdminApp>(`/api/v1/admin/apps/${encodeURIComponent(id)}`, body)
  },

  clients(appId: string) {
    return get<AdminClient[]>(`/api/v1/admin/apps/${encodeURIComponent(appId)}/clients`)
  },

  createClient(
    appId: string,
    body: {
      clientName: string
      kind: string
      redirectUris?: string[]
      scopes?: string[]
    },
  ) {
    return post<AdminClient>(`/api/v1/admin/apps/${encodeURIComponent(appId)}/clients`, body)
  },

  updateClient(appId: string, clientId: string, body: { enabled?: boolean; scopes?: string[] }) {
    return patch<AdminClient>(
      `/api/v1/admin/apps/${encodeURIComponent(appId)}/clients/${encodeURIComponent(clientId)}`,
      body,
    )
  },

  invites() {
    return get<AdminInvite[]>('/api/v1/admin/invites')
  },

  createInvite(body: { maxUses?: number; expiresAt?: string | null }) {
    return post<CreatedInvite>('/api/v1/admin/invites', body)
  },

  setInviteDisabled(codeHash: string, disabled: boolean) {
    return patch<AdminInvite>(`/api/v1/admin/invites/${encodeURIComponent(codeHash)}`, {
      disabled,
    })
  },

  deleteInvite(codeHash: string) {
    return del<void>(`/api/v1/admin/invites/${encodeURIComponent(codeHash)}`)
  },

  audit(page = 1, pageSize = 50) {
    return get<PageResponse<AuditItem>>(
      `/api/v1/admin/audit?page=${page}&pageSize=${pageSize}`,
    )
  },

  settings() {
    return get<SettingItem[]>('/api/v1/admin/settings')
  },

  updateSettings(items: SettingItem[]) {
    return patch<SettingItem[]>('/api/v1/admin/settings', items)
  },
}

