import { del, get, patch, post } from './http'
import type {
  AdminApp,
  AdminClient,
  AdminMember,
  AppJoinRequest,
  ClientDiagnostics,
  ClientSecretResult,
} from './types'

export type ClientWriteBody = {
  enabled?: boolean
  scopes?: string[]
  clientName?: string
  redirectUris?: string[]
  postLogoutRedirectUris?: string[]
  backchannelLogoutUri?: string | null
  deviceFlowEnabled?: boolean
  requireMfa?: boolean
  audience?: string | null
  accessTokenTtlSeconds?: number
  refreshTokenTtlSeconds?: number
  deviceCodeTtlSeconds?: number
}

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
    openLogin: boolean
  }) {
    return post<AdminApp>('/api/v1/developer/apps', body)
  },

  updateApp(id: string, body: {
    name?: string
    description?: string | null
    logoUrl?: string | null
    homepageUrl?: string | null
    status?: 'ACTIVE' | 'DISABLED'
    openLogin?: boolean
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
    postLogoutRedirectUris?: string[]
    backchannelLogoutUri?: string | null
    deviceFlowEnabled?: boolean
    requireMfa?: boolean
    audience?: string | null
    accessTokenTtlSeconds?: number
    refreshTokenTtlSeconds?: number
    deviceCodeTtlSeconds?: number
  }) {
    return post<AdminClient>(
      `/api/v1/developer/apps/${encodeURIComponent(appId)}/clients`,
      body,
    )
  },

  updateClient(appId: string, clientId: string, body: ClientWriteBody) {
    return patch<AdminClient>(
      `/api/v1/developer/apps/${encodeURIComponent(appId)}/clients/${encodeURIComponent(clientId)}`,
      body,
    )
  },

  rotateSecret(appId: string, clientId: string) {
    return post<ClientSecretResult>(
      `/api/v1/developer/apps/${encodeURIComponent(appId)}/clients/${encodeURIComponent(clientId)}/secrets/rotate`,
    )
  },

  diagnostics(appId: string, clientId: string) {
    return get<ClientDiagnostics>(
      `/api/v1/developer/apps/${encodeURIComponent(appId)}/clients/${encodeURIComponent(clientId)}/diagnostics`,
    )
  },

  archiveClient(appId: string, clientId: string) {
    return del<void>(
      `/api/v1/developer/apps/${encodeURIComponent(appId)}/clients/${encodeURIComponent(clientId)}`,
    )
  },

  members(appId: string) {
    return get<AdminMember[]>(`/api/v1/developer/apps/${encodeURIComponent(appId)}/members`)
  },

  updateMember(appId: string, userId: string, body: { status?: string }) {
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

  joinRequests(appId: string) {
    return get<AppJoinRequest[]>(
      `/api/v1/developer/apps/${encodeURIComponent(appId)}/join-requests`,
    )
  },

  reviewJoinRequest(
    appId: string,
    requestId: number,
    decision: 'APPROVED' | 'REJECTED',
  ) {
    return patch<AppJoinRequest>(
      `/api/v1/developer/apps/${encodeURIComponent(appId)}/join-requests/${requestId}`,
      { decision },
    )
  },
}
