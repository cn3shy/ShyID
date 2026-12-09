export type Role = 'OWNER' | 'ADMIN' | 'USER'

export interface Me {
  id: string
  username: string
  displayName: string
  avatarUrl: string | null
  bio: string | null
  role: Role
  mustChangePassword: boolean
}

export interface LoginResponse {
  user: Me
  returnTo: string | null
}

export interface RegisterResponse {
  id: string
  username: string
  displayName: string
}

export interface MyApp {
  appId: string
  name: string
  logoUrl: string | null
  homepageUrl: string | null
}

export interface SessionInfo {
  id: string
  createdAt: string
  lastAccessedAt: string
  userAgent: string | null
  current: boolean
}

export interface CsrfResponse {
  headerName: string
  parameterName: string
  token: string
}

export interface ApiErrorBody {
  error: string
  message: string
  requestId: string
}
