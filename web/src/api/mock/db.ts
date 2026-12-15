import type {
  AdminUser,
  AppEntitlement,
  DashboardStats,
  Me,
  PageResponse,
  PointTransaction,
  SessionInfo,
  VipStatus,
} from '../types'
import type { VipOrder } from '../payments'

export const now = () => new Date()

export function isoDaysFromNow(days: number): string {
  return new Date(now().getTime() + days * 24 * 60 * 60 * 1000).toISOString()
}

export function isoMinutesAgo(minutes: number): string {
  return new Date(now().getTime() - minutes * 60 * 1000).toISOString()
}

export interface DemoPlan {
  id: string
  name: string
  level: number
  durationDays: number
  priceCents: number
  currency: string
  description: string | null
}

export interface MockUser extends AdminUser {
  password: string
  avatarUrl: string | null
  bio: string | null
  balance: number
  checkedInToday: boolean
}

const createMockUser = (user: Omit<MockUser, 'avatarUrl' | 'bio'> & Partial<Pick<MockUser, 'avatarUrl' | 'bio'>>): MockUser => ({
  ...user,
  avatarUrl: user.avatarUrl ?? null,
  bio: user.bio ?? null,
})

export const users: MockUser[] = [
  createMockUser({
    id: '9f2c71a0',
    username: 'owner',
    displayName: 'Shiny Owner',
    role: 'OWNER',
    status: 'ACTIVE',
    lastLoginAt: isoMinutesAgo(2),
    createdAt: isoDaysFromNow(-312),
    password: 'DemoPass123456',
    balance: 1280,
    checkedInToday: false,
    bio: '负责 ShyID 的日常停靠与维护。',
  }),
  createMockUser({
    id: '7b04e6f2',
    username: 'aria',
    displayName: 'Aria Chen',
    role: 'ADMIN',
    status: 'ACTIVE',
    lastLoginAt: isoMinutesAgo(38),
    createdAt: isoDaysFromNow(-186),
    password: 'AriaPass123456',
    balance: 640,
    checkedInToday: true,
  }),
  createMockUser({
    id: '2ce901bd',
    username: 'rin',
    displayName: 'Rin',
    role: 'USER',
    status: 'ACTIVE',
    lastLoginAt: isoMinutesAgo(180),
    createdAt: isoDaysFromNow(-74),
    password: 'RinPass123456',
    balance: 218,
    checkedInToday: false,
  }),
  createMockUser({
    id: 'd645a8c1',
    username: 'mochi',
    displayName: 'Mochi',
    role: 'USER',
    status: 'ACTIVE',
    lastLoginAt: isoDaysFromNow(-2),
    createdAt: isoDaysFromNow(-18),
    password: 'MochiPass123456',
    balance: 65,
    checkedInToday: false,
  }),
  createMockUser({
    id: '41f9c2ae',
    username: 'cloud',
    displayName: 'Cloud',
    role: 'USER',
    status: 'DISABLED',
    lastLoginAt: isoDaysFromNow(-31),
    createdAt: isoDaysFromNow(-94),
    password: 'CloudPass123456',
    balance: 0,
    checkedInToday: false,
  }),
]

export const transactions: PointTransaction[] = [
  { id: 104, appId: null, delta: 20, type: 'EARN', source: 'CHECKIN', refType: null, refId: null, note: '每日签到', balanceAfter: 1280, createdAt: isoMinutesAgo(180) },
  { id: 103, appId: 'aurora', delta: -30, type: 'SPEND', source: 'APP', refType: 'export', refId: 'exp_882', note: '导出作品集', balanceAfter: 1260, createdAt: isoDaysFromNow(-1) },
  { id: 102, appId: 'aurora', delta: 30, type: 'REFUND', source: 'APP', refType: 'export', refId: 'exp_881', note: '导出失败退款', balanceAfter: 1290, createdAt: isoDaysFromNow(-1) },
  { id: 101, appId: null, delta: 100, type: 'EARN', source: 'VIP_MULTIPLIER', refType: null, refId: null, note: '会员签到加成', balanceAfter: 1260, createdAt: isoDaysFromNow(-2) },
]

export const sessions: SessionInfo[] = [
  { id: 'session-current', createdAt: isoDaysFromNow(-8), lastAccessedAt: isoMinutesAgo(1), userAgent: 'Chrome 142 · macOS', current: true },
  { id: 'session-phone', createdAt: isoDaysFromNow(-3), lastAccessedAt: isoMinutesAgo(52), userAgent: 'Safari · iPhone 17', current: false },
  { id: 'session-old', createdAt: isoDaysFromNow(-27), lastAccessedAt: isoDaysFromNow(-9), userAgent: 'Edge · Windows', current: false },
]

export const vipStatus: VipStatus = {
  userId: '9f2c71a0',
  active: true,
  planId: 'shine-year',
  planName: 'Shine 年度',
  level: 3,
  startedAt: isoDaysFromNow(-58),
  expiresAt: isoDaysFromNow(307),
  benefits: JSON.stringify({ pointsMultiplier: 2, dailyCheckinBonus: 20, badge: 'SHINE', supportLevel: 'PRIORITY' }),
}

export const appEntitlements: AppEntitlement[] = [
  { appId: 'aurora-studio', role: 'ADMIN', quotasJson: null },
  { appId: 'quiet-notes', role: 'MEMBER', quotasJson: null },
]

export const plans: DemoPlan[] = [
  { id: 'shine-month', name: '月度 Shine', level: 2, durationDays: 30, priceCents: 1800, currency: 'CNY', description: '2 倍光点，每日签到加成。' },
  { id: 'shine-year', name: '年度 Shine', level: 3, durationDays: 365, priceCents: 16800, currency: 'CNY', description: '更高等级、优先支持和应用权益。' },
]

export const orders: VipOrder[] = [
  { id: 'order-1002', orderNo: 'SHY-2026-1002', userId: '9f2c71a0', planId: 'shine-year', amountCents: 16800, currency: 'CNY', channel: 'WECHAT', status: 'PAID', paidAt: isoDaysFromNow(-58), createdAt: isoDaysFromNow(-58) },
  { id: 'order-1001', orderNo: 'SHY-2026-1001', userId: '9f2c71a0', planId: 'shine-month', amountCents: 1800, currency: 'CNY', channel: 'ALIPAY', status: 'PAID', paidAt: isoDaysFromNow(-88), createdAt: isoDaysFromNow(-88) },
]

export const dashboard: DashboardStats = { users: 1284, apps: 18, clients: 32 }

export function page<T>(items: T[], pageNumber: number, pageSize: number): PageResponse<T> {
  const start = (pageNumber - 1) * pageSize
  return {
    items: items.slice(start, start + pageSize),
    total: items.length,
    page: pageNumber,
    pageSize,
  }
}
