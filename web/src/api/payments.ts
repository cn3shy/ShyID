import { get, post } from './http'
import type { PageResponse } from './types'

export interface VipOrder {
  id: string
  orderNo: string
  userId: string
  planId: string
  amountCents: number
  currency: string
  channel: string
  status: string
  paidAt: string | null
  createdAt: string
}

export interface OrderCreated {
  orderId: string
  orderNo: string
  amountCents: number
  currency: string
  channel: string
  payParams: string
}

export const paymentsApi = {
  createOrder(input: { planId: string; channel: string }) {
    return post<OrderCreated>('/api/v1/vip/orders', input)
  },

  myOrders() {
    return get<VipOrder[]>('/api/v1/vip/orders')
  },

  adminOrders(userId: string, status: string, page: number, pageSize: number) {
    const params = new URLSearchParams({ page: String(page), pageSize: String(pageSize) })
    if (userId.trim()) params.set('userId', userId.trim())
    if (status) params.set('status', status)
    return get<PageResponse<VipOrder>>(`/api/v1/admin/vip/orders?${params.toString()}`)
  },

  createRefund(orderId: string, input: { amountCents: number; reason: string }) {
    return post<Record<string, unknown>>(
      `/api/v1/admin/vip/orders/${encodeURIComponent(orderId)}/refunds`,
      input,
    )
  },

  adminRefunds(orderId: string) {
    const query = orderId.trim() ? `?orderId=${encodeURIComponent(orderId.trim())}` : ''
    return get<Array<Record<string, unknown>>>(`/api/v1/admin/vip/refunds${query}`)
  },
}
