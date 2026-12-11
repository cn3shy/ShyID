import { api } from './http'
import type { PointTransaction } from './types'

export const pointsAdminApi = {
  overview(userId: string, page: number, pageSize: number) {
    return api<AdminPointsOverview>(
      `/api/v1/admin/points/${encodeURIComponent(userId)}?page=${page}&pageSize=${pageSize}`,
    )
  },

  adjust(
    userId: string,
    body: { amount: number; reason: string },
    idempotencyKey: string,
  ) {
    return api<{ userId: string; balance: number }>(
      `/api/v1/admin/points/${encodeURIComponent(userId)}/adjust`,
      { method: 'POST', body, headers: { 'Idempotency-Key': idempotencyKey } },
    )
  },
}

export interface AdminPointsOverview {
  balance: number
  items: PointTransaction[]
  total: number
  page: number
  pageSize: number
}
