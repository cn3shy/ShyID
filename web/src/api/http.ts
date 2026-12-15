import { clearCsrf, currentCsrf, ensureCsrf } from './csrf'
import { apiUrl } from '@/config'
import type { ApiErrorBody } from './types'

export class ApiError extends Error {
  readonly status: number
  readonly code: string
  readonly requestId: string

  constructor(status: number, body: Partial<ApiErrorBody>) {
    super(body.message || '请求失败')
    this.status = status
    this.code = body.error || 'request_failed'
    this.requestId = body.requestId || ''
  }
}

interface RequestOptions {
  method?: 'GET' | 'POST' | 'PATCH' | 'PUT' | 'DELETE'
  body?: unknown
  headers?: Record<string, string>
}

export async function api<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const method = options.method ?? 'GET'

  const headers = new Headers(options.headers)
  headers.set('Accept', 'application/json')

  if (options.body !== undefined) {
    headers.set('Content-Type', 'application/json')
  }

  if (method !== 'GET') {
    const token = await ensureCsrf()
    headers.set(currentCsrf()?.headerName ?? 'X-CSRF-TOKEN', token)
  }

  const response = await fetch(apiUrl(path), {
    method,
    headers,
    credentials: 'include',
    body: options.body === undefined ? undefined : JSON.stringify(options.body),
  })

  if (response.status === 204) {
    return undefined as T
  }

  const text = await response.text()
  let data: unknown = null
  if (text) {
    try {
      data = JSON.parse(text)
    } catch {
      data = null
    }
  }

  if (!response.ok) {
    if (response.status === 401) {
      clearCsrf()
    }
    const body = (data ?? {}) as Partial<ApiErrorBody>
    throw new ApiError(response.status, body)
  }

  return data as T
}

export const get = <T>(path: string) => api<T>(path)
export const post = <T>(path: string, body?: unknown) => api<T>(path, { method: 'POST', body })

export async function postForm<T>(path: string, form: FormData): Promise<T> {
  const headers = new Headers({ Accept: 'application/json' })
  const token = await ensureCsrf()
  headers.set(currentCsrf()?.headerName ?? 'X-CSRF-TOKEN', token)

  const response = await fetch(apiUrl(path), {
    method: 'POST',
    headers,
    credentials: 'include',
    body: form,
  })

  if (response.status === 204) {
    return undefined as T
  }

  const text = await response.text()
  let data: unknown = null
  if (text) {
    try {
      data = JSON.parse(text)
    } catch {
      data = null
    }
  }
  if (!response.ok) {
    if (response.status === 401) clearCsrf()
    throw new ApiError(response.status, (data ?? {}) as Partial<ApiErrorBody>)
  }
  return data as T
}
export const patch = <T>(path: string, body?: unknown) => api<T>(path, { method: 'PATCH', body })
export const del = <T>(path: string, body?: unknown) => api<T>(path, { method: 'DELETE', body })
