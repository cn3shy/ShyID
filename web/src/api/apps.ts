import { del, get } from './http'
import type { MyApp } from './types'

export const appsApi = {
  listMine() {
    return get<MyApp[]>('/api/v1/me/apps')
  },

  revoke(appId: string) {
    return del<void>(`/api/v1/me/apps/${encodeURIComponent(appId)}/consent`)
  },
}
