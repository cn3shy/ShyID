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
  user: Me | null
  returnTo: string | null
  mfaRequired: boolean
  mfaTicket: string | null
}

export interface MfaStatus {
  enabled: boolean
}

export interface MfaSetup {
  secret: string
  otpauthUri: string
}

export interface MfaRecovery {
  recoveryCodes: string[]
}

export interface DockInfo {
  dockNo: string
  appName: string
  logoUrl: string | null
  homepageUrl: string | null
  dockedAt: string
}

export interface AdminMember {
  id: number
  appId: string
  userId: string
  username: string
  displayName: string
  avatarUrl: string | null
  role: string
  status: 'ACTIVE' | 'DISABLED'
  source: 'MANUAL' | 'DEFAULT' | 'VIP'
  expiresAt: string | null
  createdAt: string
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

export interface PageResponse<T> {
  items: T[]
  total: number
  page: number
  pageSize: number
}

export interface DashboardStats {
  users: number
  apps: number
  clients: number
}

export interface AdminUser {
  id: string
  username: string
  displayName: string
  role: Role
  status: 'ACTIVE' | 'DISABLED' | 'DELETED'
  lastLoginAt: string | null
  createdAt: string
}

export interface AdminApp {
  id: string
  dockNo: string
  name: string
  description: string | null
  logoUrl: string | null
  homepageUrl: string | null
  type: 'FIRST_PARTY' | 'THIRD_PARTY' | 'SERVICE'
  status: 'ACTIVE' | 'DISABLED'
  createdAt: string
}

export interface AdminClient {
  clientId: string
  clientName: string
  kind: 'WEB' | 'PUBLIC' | 'SERVICE'
  enabled: boolean
  clientSecret: string | null
}

export interface AdminInvite {
  codeHash: string
  maxUses: number
  usedCount: number
  expiresAt: string | null
  disabled: boolean
  createdAt: string
}

export interface CreatedInvite {
  code: string
  codeHash: string
  maxUses: number
  expiresAt: string | null
}

export interface AuditItem {
  id: number
  actorUserId: string | null
  action: string
  targetType: string | null
  targetId: string | null
  ipHash: string | null
  createdAt: string
}

export interface SettingItem {
  key: string
  valueJson: string
}

export interface PointTransaction {
  id: number
  appId: string | null
  delta: number
  type: 'EARN' | 'SPEND' | 'REFUND' | 'ADJUST' | 'EXPIRE'
  source: 'SIGNUP' | 'CHECKIN' | 'ADMIN' | 'APP' | 'CARD' | 'VIP_MULTIPLIER'
  refType: string | null
  refId: string | null
  note: string | null
  balanceAfter: number
  createdAt: string
}
