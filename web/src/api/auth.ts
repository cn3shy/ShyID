import { get, patch, post } from './http'
import type { LoginResponse, Me, RegisterResponse } from './types'

export const authApi = {
  login(username: string, password: string) {
    return post<LoginResponse>('/api/v1/auth/login', { username, password })
  },

  register(input: {
    inviteCode: string
    username: string
    password: string
    displayName?: string
  }) {
    return post<RegisterResponse>('/api/v1/auth/register', input)
  },

  logout() {
    return post<void>('/api/v1/auth/logout')
  },

  me() {
    return get<Me>('/api/v1/me')
  },

  changePassword(currentPassword: string, newPassword: string) {
    return post<void>('/api/v1/me/password', { currentPassword, newPassword })
  },

  updateProfile(input: { displayName?: string; avatarUrl?: string | null; bio?: string | null }) {
    return patch<Me>('/api/v1/me', input)
  },
}
