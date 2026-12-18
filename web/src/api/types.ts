export type Role = 'OWNER' | 'ADMIN' | 'DEVELOPER' | 'USER'
export type RegistrationMode = 'OPEN' | 'INVITE_ONLY' | 'CLOSED'

export interface Me {
  id: string
  username: string
  displayName: string
  avatarUrl: string | null
  bio: string | null
  email: string | null
  emailVerified: boolean
  passwordSet: boolean
  role: Role
  mustChangePassword: boolean
}

export interface LoginResponse {
  user: Me | null
  returnTo: string | null
  mfaRequired: boolean
  mfaTicket: string | null
  mfaEnrollmentRequired: boolean
}

export interface AuthConfig {
  passkeyLoginEnabled: boolean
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

export interface MfaLoginResult {
  login: LoginResponse
  recoveryCodes: string[]
}

export interface AccountResult {
  accepted: boolean
  message: string
}

export interface EmailVerificationResult {
  email: string
  emailVerified: boolean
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
  scopes: string[]
  authorizedAt: string | null
  lastUsedAt: string | null
}

export interface SessionInfo {
  id: string
  createdAt: string
  lastAccessedAt: string
  userAgent: string | null
  ipHash: string | null
  methods: string[]
  acr: string | null
  expiresAt: string | null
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

export interface AdminUser {
  id: string
  username: string
  displayName: string
  email: string | null
  bio: string | null
  avatarUrl: string | null
  role: Role
  status: 'ACTIVE' | 'DISABLED' | 'DELETED'
  lastLoginAt: string | null
  createdAt: string
}

export interface AdminApp {
  id: string
  name: string
  description: string | null
  logoUrl: string | null
  homepageUrl: string | null
  ownerUserId: string | null
  ownerUsername: string | null
  ownerDisplayName: string | null
  status: 'ACTIVE' | 'DISABLED'
  openLogin: boolean
  createdAt: string
}

export interface OAuthScopeDefinition {
  code: string
  label: string
  description: string
  required: boolean
  requiresIdentityScope: boolean
}

export interface AdminClient {
  clientId: string
  clientName: string
  kind: 'WEB' | 'PUBLIC'
  enabled: boolean
  scopes: string[]
  redirectUris: string[]
  postLogoutRedirectUris: string[]
  backchannelLogoutUri: string | null
  deviceFlowEnabled: boolean
  requireMfa: boolean
  audience: string | null
  accessTokenTtlSeconds: number
  refreshTokenTtlSeconds: number
  deviceCodeTtlSeconds: number
  archived: boolean
  secretRotationPending: boolean
  secretGraceExpiresAt: string | null
  clientSecret: string | null
}

export interface ClientSecretResult {
  clientId: string
  clientSecret: string
  previousSecretExpiresAt: string | null
}

export interface ClientDiagnostics {
  healthy: boolean
  checks: string[]
}

export interface PasskeyInfo {
  credentialId: string
  label: string
  transports: string[]
  createdAt: string
  lastUsedAt: string | null
  backupEligible: boolean
  backupState: boolean
}

export interface AdminMember {
  id: number
  appId: string
  userId: string
  username: string
  status: 'ACTIVE' | 'DISABLED'
  createdAt: string
}

export interface AppJoinRequest {
  id: number
  appId: string
  userId: string
  username: string
  displayName: string
  avatarUrl: string | null
  note: string | null
  status: 'PENDING' | 'APPROVED' | 'REJECTED' | 'CANCELED'
  createdAt: string
  reviewedAt: string | null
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
  actorUsername: string | null
  actorDisplayName: string | null
  action: string
  targetType: string | null
  targetId: string | null
  detail: string | null
  ipHash: string | null
  createdAt: string
}

export interface AuditQuery {
  query?: string
  targetType?: string
  from?: string
  to?: string
  page?: number
  pageSize?: number
}

export interface SettingItem {
  key: string
  valueJson: string
}


