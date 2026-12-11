/**
 * Frontend/backend separation: the SPA calls the API origin directly.
 * Empty in dev (Vite proxy keeps relative paths same-origin); set
 * VITE_API_BASE_URL (e.g. https://api.example.com) at build time in prod.
 */
export const API_BASE: string = (import.meta.env.VITE_API_BASE_URL ?? '').replace(/\/+$/, '')

export function apiUrl(path: string): string {
  return API_BASE + path
}
