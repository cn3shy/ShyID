import { del, get, patch, post, postForm } from './http'
import type { LoginResponse, Me, MfaRecovery, MfaSetup, MfaStatus, RegisterResponse } from './types'

export interface MfaLoginInput {
  mfaTicket: string
  totp: string
}

export const authApi = {
  login(username: string, password: string, mfa?: MfaLoginInput) {
    return post<LoginResponse>('/api/v1/auth/login', {
      username,
      password,
      mfaTicket: mfa?.mfaTicket,
      totp: mfa?.totp,
    })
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

  updateProfile(input: { displayName?: string; bio?: string | null }) {
    return patch<Me>('/api/v1/me', input)
  },

  uploadAvatar(file: File) {
    const form = new FormData()
    form.append('file', file)
    return postForm<void>('/api/v1/me/avatar', form)
  },

  mfaStatus() {
    return get<MfaStatus>('/api/v1/me/mfa')
  },

  mfaSetup() {
    return post<MfaSetup>('/api/v1/me/mfa/setup')
  },

  mfaEnable(code: string) {
    return post<MfaRecovery>('/api/v1/me/mfa/enable', { code })
  },

  mfaDisable(password: string, code: string) {
    return del<void>('/api/v1/me/mfa', { password, code })
  },

  mfaRegenerateRecoveryCodes(code: string) {
    return post<MfaRecovery>('/api/v1/me/mfa/recovery-codes', { code })
  },
}
