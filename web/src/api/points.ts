import { get, post } from './http'
import type { PageResponse, PointTransaction } from './types'

export const pointsApi = {
  balance() {
    return get<{ userId: string; balance: number }>('/api/v1/points/me')
  },

  transactions(page = 1, pageSize = 20) {
    return get<PageResponse<PointTransaction>>(
      `/api/v1/points/transactions?page=${page}&pageSize=${pageSize}`,
    )
  },

  checkin() {
    return post<{ checkedIn: boolean; reward: number; balance: number }>(
      '/api/v1/points/checkin',
    )
  },
}
