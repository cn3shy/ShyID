import { apiUrl } from '@/config'
import type { CsrfResponse } from './types'

let token: string | null = null
let headerName = 'X-CSRF-TOKEN'

export function clearCsrf(): void {
  token = null
}

export function currentCsrf(): { token: string; headerName: string } | null {
  return token ? { token, headerName } : null
}

export async function ensureCsrf(): Promise<string> {
  if (token) {
    return token
  }
  if (__SHYID_MOCK__) {
    token = 'demo-csrf-token'
    headerName = 'X-DEMO-CSRF'
    return token
  }
  const response = await fetch(apiUrl('/api/v1/csrf'), {
    credentials: 'include',
    headers: { Accept: 'application/json' },
  })
  if (!response.ok) {
    throw new Error('Could not initialize CSRF token')
  }
  const data = (await response.json()) as CsrfResponse
  token = data.token
  headerName = data.headerName || 'X-CSRF-TOKEN'
  return token
}

export async function refreshCsrf(): Promise<string> {
  clearCsrf()
  return ensureCsrf()
}
