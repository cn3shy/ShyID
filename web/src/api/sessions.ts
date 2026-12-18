import { del, get, post } from './http'
import type { SessionInfo } from './types'

export const sessionsApi = {
  list() {
    return get<SessionInfo[]>('/api/v1/sessions')
  },

  revoke(id: string) {
    return del<void>(`/api/v1/sessions/${encodeURIComponent(id)}`)
  },

  revokeAllOthers() {
    return post<void>('/api/v1/sessions/revoke-all')
  },

  logoutAll() {
    return post<void>('/api/v1/sessions/logout-all')
  },
}
