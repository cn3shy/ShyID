import { del, get } from './http'

export interface BoundIdentity {
  id: number
  provider: string
  displayName: string | null
  avatarUrl: string | null
  createdAt: string
}

export const identityApi = {
  providers() {
    return get<Array<{ id: string; displayName: string }>>('/api/v1/auth/providers')
  },

  myIdentities() {
    return get<BoundIdentity[]>('/api/v1/me/identities')
  },

  unlink(identityId: number) {
    return del<void>(`/api/v1/me/identities/${identityId}`)
  },
}
