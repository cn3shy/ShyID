import { api, get, patch, post } from './http'
import type { AdminVipPlan, AdminVipSubscription, PageResponse } from './types'

export interface VipPlanInput {
  id?: string
  name: string
  level?: number
  description?: string
  durationDays?: number
  priceCents?: number
  currency?: string
  benefits?: Record<string, unknown>
  appEntitlements?: Record<string, unknown>
  active?: boolean
  sort?: number
}

export const vipAdminApi = {
  listPlans() {
    return get<AdminVipPlan[]>('/api/v1/admin/vip/plans')
  },

  createPlan(input: VipPlanInput) {
    return post<AdminVipPlan>('/api/v1/admin/vip/plans', input)
  },

  updatePlan(planId: string, input: VipPlanInput) {
    return patch<AdminVipPlan>(
      `/api/v1/admin/vip/plans/${encodeURIComponent(planId)}`,
      input,
    )
  },

  listSubscriptions(userId: string, status: string, page: number, pageSize: number) {
    const params = new URLSearchParams({ page: String(page), pageSize: String(pageSize) })
    if (userId.trim()) {
      params.set('userId', userId.trim())
    }
    if (status) {
      params.set('status', status)
    }
    return get<PageResponse<AdminVipSubscription>>(
      `/api/v1/admin/vip/subscriptions?${params.toString()}`,
    )
  },

  grant(input: { userId: string; planId: string; days?: number }) {
    return post<AdminVipSubscription>('/api/v1/admin/vip/subscriptions', input)
  },

  cancel(subscriptionId: number) {
    return api<AdminVipSubscription>(
      `/api/v1/admin/vip/subscriptions/${subscriptionId}`,
      { method: 'PATCH', body: { action: 'cancel' } },
    )
  },
}
