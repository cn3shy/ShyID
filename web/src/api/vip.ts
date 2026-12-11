import { get } from './http'
import type { Entitlements, VipStatus } from './types'

export const vipApi = {
  myVip() {
    return get<VipStatus>('/api/v1/me/vip')
  },

  myEntitlements() {
    return get<Entitlements>('/api/v1/me/entitlements')
  },

  purchasablePlans() {
    return get<Array<{ id: string; name: string; level: number; durationDays: number;
      priceCents: number; currency: string; description: string | null }>>('/api/v1/vip/plans')
  },
}
