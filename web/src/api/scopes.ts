import { get } from './http'
import type { OAuthScopeDefinition } from './types'

export const scopesApi = {
  list() {
    return get<OAuthScopeDefinition[]>('/api/v1/oauth-scopes')
  },
}
