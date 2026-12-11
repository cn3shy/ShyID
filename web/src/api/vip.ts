import { get } from './http'
import type { Entitlements, VipStatus } from './types'

export const vipApi = {
  myVip() {
    return get<VipStatus>('/api/v1/me/vip')
  },

  myEntitlements() {
    return get<Entitlements>('/api/v1/me/entitlements')
  },
}
