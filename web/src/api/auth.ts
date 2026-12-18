import { del, get, patch, post, postForm } from './http'
import type {
  AccountResult,
  AuthConfig,
  EmailVerificationResult,
  LoginResponse,
  Me,
  MfaLoginResult,
  MfaRecovery,
  MfaSetup,
  MfaStatus,
  RegisterResponse,
} from './types'

export interface MfaLoginInput {
  mfaTicket: string
  totp: string
}

export interface MfaEnrollmentInput {
  mfaTicket: string
  code: string
}

function hashFragment(): URLSearchParams {
  const raw = window.location.hash.startsWith('#') ? window.location.hash.slice(1) : ''
  return new URLSearchParams(raw)
}

export const authApi = {
  config() {
    return get<AuthConfig>('/api/v1/auth/config')
  },

  login(username: string, password: string, mfa?: MfaLoginInput) {
    const fragment = hashFragment()
    return post<LoginResponse>('/api/v1/auth/login', {
      username,
      password,
      mfaTicket: mfa?.mfaTicket ?? fragment.get('mfaTicket') ?? undefined,
      totp: mfa?.totp ?? undefined,
    })
  },

  mfaEnrollmentSetup(mfaTicket: string) {
    return post<MfaSetup>('/api/v1/auth/mfa/enrollment/setup', { mfaTicket })
  },

  mfaEnrollmentComplete(input: MfaEnrollmentInput) {
    return post<MfaLoginResult>('/api/v1/auth/mfa/enrollment/complete', input)
  },

  register(input: {
    inviteCode: string
    username: string
    password: string
    displayName?: string
    email?: string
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

  setPassword(newPassword: string) {
    return post<Me>('/api/v1/me/password/set', { newPassword })
  },

  requestEmailVerification(email: string) {
    return post<Me>('/api/v1/me/email/verification', { email })
  },

  confirmEmail(token: string) {
    return post<EmailVerificationResult>('/api/v1/auth/email/confirm', { token })
  },

  forgotPassword(email: string) {
    return post<AccountResult>('/api/v1/auth/password/forgot', { email })
  },

  resetPassword(token: string, newPassword: string) {
    return post<void>('/api/v1/auth/password/reset', { token, newPassword })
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
