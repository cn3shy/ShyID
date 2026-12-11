import { api, get, post } from './http'

export interface AppWebhook {
  id: number
  appId: string
  url: string
  events: string
  enabled: boolean
  createdAt: string
}

export interface WebhookDelivery {
  id: number
  eventId: string
  eventType: string
  status: string
  attempts: number
  lastError: string | null
  createdAt: string
}

export const webhookApi = {
  list(appId: string) {
    return get<AppWebhook[]>(
      `/api/v1/admin/apps/${encodeURIComponent(appId)}/webhooks`,
    )
  },

  create(appId: string, input: { url: string; events: string[] }) {
    return post<{ secret: string }>(
      `/api/v1/admin/apps/${encodeURIComponent(appId)}/webhooks`,
      input,
    )
  },

  toggle(appId: string, webhookId: number, enabled: boolean) {
    return api<void>(
      `/api/v1/admin/apps/${encodeURIComponent(appId)}/webhooks/${webhookId}`,
      { method: 'PATCH', body: { enabled } },
    )
  },

  remove(appId: string, webhookId: number) {
    return api<void>(
      `/api/v1/admin/apps/${encodeURIComponent(appId)}/webhooks/${webhookId}`,
      { method: 'DELETE' },
    )
  },

  deliveries(appId: string, webhookId: number) {
    return get<WebhookDelivery[]>(
      `/api/v1/admin/apps/${encodeURIComponent(appId)}/webhooks/${webhookId}/deliveries`,
    )
  },
}
