import { get, post } from './http'
import type { Card } from './types'

export const cardsApi = {
  redeem(code: string) {
    return post<{ type: string; pointsAwarded: number | null; planName: string | null }>(
      '/api/v1/cards/redeem',
      { code },
    )
  },

  myCards() {
    return get<Card[]>('/api/v1/me/cards')
  },
}
