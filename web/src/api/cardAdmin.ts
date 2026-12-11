import { api, get } from './http'
import type { Card, PageResponse } from './types'

export interface CardBatch {
  id: number
  batchNo: string
  type: 'POINTS' | 'VIP'
  pointsAmount: number | null
  planId: string | null
  durationDays: number | null
  quantity: number
  expiresAt: string | null
  note: string | null
  createdAt: string
  active: number
  redeemed: number
  disabled: number
  expired: number
  codes?: string[]
}

export const cardAdminApi = {
  createBatch(input: {
    type: string
    pointsAmount?: number
    planId?: string
    durationDays?: number
    quantity: number
    expiresAt?: string
    note?: string
  }, idempotencyKey: string) {
    return api<CardBatch>('/api/v1/admin/cards/batches', {
      method: 'POST',
      body: input,
      headers: { 'Idempotency-Key': idempotencyKey },
    })
  },

  listBatches() {    return get<CardBatch[]>('/api/v1/admin/cards/batches')
  },

  listCards(batchId: number | null, status: string, page: number, pageSize: number) {
    const params = new URLSearchParams({ page: String(page), pageSize: String(pageSize) })
    if (batchId) params.set('batchId', String(batchId))
    if (status) params.set('status', status)
    return get<PageResponse<Card>>(`/api/v1/admin/cards?${params.toString()}`)
  },

  disableCard(cardId: number) {
    return api<void>(`/api/v1/admin/cards/${cardId}/disable`, { method: 'POST' })
  },

  disableBatch(batchId: number) {
    return api<void>(`/api/v1/admin/cards/batches/${batchId}/disable`, { method: 'POST' })
  },
}
