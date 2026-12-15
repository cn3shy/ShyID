import { del, get, patch, post } from './http'
import type {
  AdminApp,
  AdminClient,
  AdminMember,
} from './types'

export const developerApi = {
  apps() {
    return get<AdminApp[]>('/api/v1/developer/apps')
  },

  createApp(body: {
    id?: string
    name: string
    description?: string | null
    logoUrl?: string | null
    homepageUrl?: string | null
    identityScopeMode?: 'ALL' | 'APP'
    identityScopeAppId?: string | null
  }) {
    return post<AdminApp>('/api/v1/developer/apps', body)
  },

  updateApp(id: string, body: {
    name?: string
    description?: string | null
    logoUrl?: string | null
    homepageUrl?: string | null
    identityScopeMode?: 'ALL' | 'APP'
    identityScopeAppId?: string | null
    status?: 'ACTIVE' | 'DISABLED'
  }) {
    return patch<AdminApp>(`/api/v1/developer/apps/${encodeURIComponent(id)}`, body)
  },

  clients(appId: string) {
    return get<AdminClient[]>(`/api/v1/developer/apps/${encodeURIComponent(appId)}/clients`)
  },

  createClient(appId: string, body: {
    clientName: string
    kind: 'WEB' | 'PUBLIC'
    redirectUris: string[]
    scopes: string[]
  }) {
    return post<AdminClient>(
      `/api/v1/developer/apps/${encodeURIComponent(appId)}/clients`,
      body,
    )
  },

  updateClient(appId: string, clientId: string, body: { enabled?: boolean; scopes?: string[] }) {
    return patch<AdminClient>(
      `/api/v1/developer/apps/${encodeURIComponent(appId)}/clients/${encodeURIComponent(clientId)}`,
      body,
    )
  },

  members(appId: string) {
    return get<AdminMember[]>(`/api/v1/developer/apps/${encodeURIComponent(appId)}/members`)
  },

  addMember(appId: string, body: { userId: string; role: string }) {
    return post<AdminMember>(
      `/api/v1/developer/apps/${encodeURIComponent(appId)}/members`,
      body,
    )
  },

  updateMember(appId: string, userId: string, body: { role?: string; status?: string }) {
    return patch<AdminMember>(
      `/api/v1/developer/apps/${encodeURIComponent(appId)}/members/${encodeURIComponent(userId)}`,
      body,
    )
  },

  removeMember(appId: string, userId: string) {
    return del<void>(
      `/api/v1/developer/apps/${encodeURIComponent(appId)}/members/${encodeURIComponent(userId)}`,
    )
  },
}
