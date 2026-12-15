import { del, get, patch, post } from './http'
import type { AdminMember } from './types'

export const membersApi = {
  list(appId: string) {
    return get<AdminMember[]>(`/api/v1/admin/apps/${encodeURIComponent(appId)}/members`)
  },

  add(appId: string, input: { userId: string; roles?: string[] }) {
    return post<AdminMember>(`/api/v1/admin/apps/${encodeURIComponent(appId)}/members`, input)
  },

  update(appId: string, userId: string, input: { roles?: string[]; status?: string }) {
    return patch<AdminMember>(
      `/api/v1/admin/apps/${encodeURIComponent(appId)}/members/${encodeURIComponent(userId)}`,
      input,
    )
  },

  remove(appId: string, userId: string) {
    return del<void>(
      `/api/v1/admin/apps/${encodeURIComponent(appId)}/members/${encodeURIComponent(userId)}`,
    )
  },
}

