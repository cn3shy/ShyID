import type { Me, PageResponse } from '../types'
import type { VipOrder } from '../payments'
import {
  appEntitlements,
  dashboard,
  isoDaysFromNow,
  orders,
  page,
  plans,
  sessions,
  transactions,
  users,
  vipStatus,
} from './db'

let orderSeed = 1002

const AUTH_KEY = 'shyid.mock.userId'

function currentUserId(): string | null {
  return sessionStorage.getItem(AUTH_KEY)
}

class MockRequestError extends Error {
  constructor(readonly status: number, readonly message: string) {
    super(message)
  }
}

function requireUser(): MockUserForHandler {
  const userId = currentUserId()
  if (!userId) {
    throw new MockRequestError(401, '登录状态已失效')
  }
  return users.find((item) => item.id === userId) ?? users[0]
}

type MockUserForHandler = (typeof users)[number]

function toMe(user: MockUserForHandler): Me {
  return {
    id: user.id,
    username: user.username,
    displayName: user.displayName,
    avatarUrl: user.avatarUrl,
    bio: user.bio,
    role: user.role,
    mustChangePassword: false,
  }
}

function readBody<T>(body: unknown): T {
  return (body ?? {}) as T
}

function delayed<T>(value: T, milliseconds = 140): Promise<T> {
  return new Promise((resolve) => setTimeout(() => resolve(value), milliseconds))
}

function routeId(path: string, prefix: string): string {
  return decodeURIComponent(path.slice(prefix.length))
}

export async function handleMockRequest<T>(method: string, path: string, body: unknown): Promise<T> {
  const [pathname] = path.split('?')

  if (pathname === '/api/v1/auth/login' && method === 'POST') {
    const input = readBody<{ username?: string; password?: string }>(body)
    const user = users.find((item) => item.username === input.username?.trim())
    if (!user || user.password !== input.password || user.status !== 'ACTIVE') {
      throw new MockRequestError(401, '用户名或密码不正确')
    }
    sessionStorage.setItem(AUTH_KEY, user.id)
    user.lastLoginAt = new Date().toISOString()
    return delayed({
      user: toMe(user),
      returnTo: null,
      mfaRequired: false,
      mfaTicket: null,
    } as T)
  }

  if (pathname === '/api/v1/auth/logout' && method === 'POST') {
    sessionStorage.removeItem(AUTH_KEY)
    return delayed(undefined as T)
  }

  if (pathname === '/api/v1/me') {
    if (method === 'GET') {
      return delayed(toMe(requireUser()) as T)
    }
    if (method === 'PATCH') {
      const user = requireUser()
      const input = readBody<Partial<Pick<Me, 'displayName' | 'avatarUrl' | 'bio'>>>(body)
      if (input.displayName !== undefined) {
        user.displayName = input.displayName
      }
      user.avatarUrl = input.avatarUrl?.trim() ? input.avatarUrl : null
      user.bio = input.bio?.trim() ? input.bio : null
      return delayed(toMe(user) as T)
    }
  }

  if (pathname === '/api/v1/points/me' && method === 'GET') {
    const user = requireUser()
    return delayed({ balance: user.balance, transactions } as T)
  }

  if (pathname === '/api/v1/points/checkin' && method === 'POST') {
    const user = requireUser()
    if (user.checkedInToday) {
      throw new MockRequestError(409, '今天已经签到过了')
    }
    user.checkedInToday = true
    user.balance += 20
    transactions.unshift({
      id: Date.now(),
      appId: null,
      delta: 20,
      type: 'EARN',
      source: 'CHECKIN',
      refType: null,
      refId: null,
      note: '每日签到',
      balanceAfter: user.balance,
      createdAt: new Date().toISOString(),
    })
    return delayed({ checkedIn: true, reward: 20, balance: user.balance } as T)
  }

  if (pathname === '/api/v1/points/transactions' && method === 'GET') {
    requireUser()
    const query = new URLSearchParams(path.split('?')[1] ?? '')
    return delayed(
      page(
        transactions,
        Number(query.get('page') ?? 1),
        Number(query.get('pageSize') ?? 20),
      ) as T,
    )
  }

  if (pathname === '/api/v1/sessions' && method === 'GET') {
    requireUser()
    return delayed(sessions as T)
  }

  if (pathname?.startsWith('/api/v1/sessions/') && method === 'DELETE') {
    requireUser()
    const id = routeId(pathname, '/api/v1/sessions/')
    const index = sessions.findIndex((item) => item.id === id)
    if (index >= 0) {
      sessions.splice(index, 1)
    }
    return delayed(undefined as T)
  }

  if (pathname === '/api/v1/sessions/revoke-all' && method === 'POST') {
    requireUser()
    for (let index = sessions.length - 1; index >= 0; index -= 1) {
      if (!sessions[index].current) {
        sessions.splice(index, 1)
      }
    }
    return delayed(undefined as T)
  }

  if (pathname === '/api/v1/me/cards' && method === 'GET') {
    requireUser()
    return delayed([] as T)
  }

  if (pathname === '/api/v1/me/entitlements' && method === 'GET') {
    requireUser()
    return delayed({ vip: vipStatus, apps: appEntitlements } as T)
  }

  if (pathname === '/api/v1/me/vip' && method === 'GET') {
    requireUser()
    return delayed(vipStatus as T)
  }

  if (pathname === '/api/v1/vip/plans' && method === 'GET') {
    requireUser()
    return delayed(plans as T)
  }

  if (pathname === '/api/v1/vip/orders' && method === 'GET') {
    requireUser()
    return delayed(orders as T)
  }

  if (pathname === '/api/v1/vip/orders' && method === 'POST') {
    requireUser()
    const input = readBody<{ planId?: string }>(body)
    const plan = plans.find((item) => item.id === input.planId)
    if (!plan) {
      throw new MockRequestError(404, '套餐不存在')
    }
    orderSeed += 1
    const order: VipOrder = {
      id: `order-${orderSeed}`,
      orderNo: `SHY-DEMO-${orderSeed}`,
      userId: requireUser().id,
      planId: plan.id,
      amountCents: plan.priceCents,
      currency: plan.currency,
      channel: 'WECHAT',
      status: 'CREATED',
      paidAt: null,
      createdAt: new Date().toISOString(),
    }
    orders.unshift(order)
    return delayed({
      orderId: order.id,
      orderNo: order.orderNo,
      amountCents: order.amountCents,
      currency: order.currency,
      channel: order.channel,
      payParams: 'demo://pay?token=demo-payment-token',
    } as T)
  }

  if (pathname === '/api/v1/admin/dashboard' && method === 'GET') {
    requireUser()
    return delayed(dashboard as T)
  }

  if (pathname === '/api/v1/me/mfa' && method === 'GET') {
    requireUser()
    return delayed({ enabled: false } as T)
  }

  if (pathname === '/api/v1/me/apps' && method === 'GET') {
    requireUser()
    return delayed([] as T)
  }

  if (pathname === '/api/v1/me/identities' && method === 'GET') {
    requireUser()
    return delayed([] as T)
  }

  if (pathname === '/api/v1/admin/apps' && method === 'GET') {
    requireUser()
    return delayed([
      {
        id: 'aurora-studio',
        dockNo: 'AURORA',
        name: 'Aurora Studio',
        description: '作品集与创作工作台',
        logoUrl: null,
        homepageUrl: 'https://aurora.example.com',
        type: 'THIRD_PARTY',
        status: 'ACTIVE',
        createdAt: isoDaysFromNow(-120),
      },
      {
        id: 'quiet-notes',
        dockNo: 'QUIET',
        name: 'Quiet Notes',
        description: '轻量笔记与灵感收集',
        logoUrl: null,
        homepageUrl: 'https://notes.example.com',
        type: 'FIRST_PARTY',
        status: 'ACTIVE',
        createdAt: isoDaysFromNow(-64),
      },
    ] as T)
  }

  if (pathname === '/api/v1/admin/vip/plans' && method === 'GET') {
    requireUser()
    return delayed(plans as T)
  }

  if (pathname === '/api/v1/admin/vip/orders' && method === 'GET') {
    requireUser()
    return delayed(page(orders, 1, 20) as T)
  }

  if (pathname === '/api/v1/admin/vip/subscriptions' && method === 'GET') {
    requireUser()
    return delayed(page([], 1, 20) as T)
  }

  if (pathname === '/api/v1/admin/invites' && method === 'GET') {
    requireUser()
    return delayed([] as T)
  }

  if (pathname === '/api/v1/admin/settings' && method === 'GET') {
    requireUser()
    return delayed([] as T)
  }

  if (pathname === '/api/v1/admin/audit' && method === 'GET') {
    requireUser()
    return delayed(page([], 1, 50) as T)
  }

  if (pathname === '/api/v1/admin/users' && method === 'GET') {
    requireUser()
    const query = new URLSearchParams(path.split('?')[1] ?? '')
    const keyword = (query.get('query') ?? '').toLowerCase()
    const filtered = users.filter((user) =>
      !keyword ||
      user.username.toLowerCase().includes(keyword) ||
      user.displayName.toLowerCase().includes(keyword),
    )
    return delayed(page(filtered, Number(query.get('page') ?? 1), Number(query.get('pageSize') ?? 20)) as PageResponse<MockUserForHandler> as T)
  }

  if (pathname?.startsWith('/api/v1/admin/users/') && method === 'PATCH') {
    requireUser()
    const id = routeId(pathname, '/api/v1/admin/users/')
    const user = users.find((item) => item.id === id)
    if (!user) {
      throw new MockRequestError(404, '用户不存在')
    }
    const input = readBody<{ status?: 'ACTIVE' | 'DISABLED' }>(body)
    if (input.status) {
      user.status = input.status
    }
    return delayed(toMe(user) as unknown as T)
  }

  if (pathname?.endsWith('/reset-password') && method === 'POST') {
    requireUser()
    return delayed({ temporaryPassword: `Demo-${Math.random().toString(36).slice(2, 10)}` } as T)
  }

  if (method === 'GET') {
    requireUser()
    const query = new URLSearchParams(path.split('?')[1] ?? '')
    const pageNumber = Number(query.get('page') ?? 1)
    const pageSize = Number(query.get('pageSize') ?? 20)
    const pathParts = pathname?.split('/') ?? []
    if (
      pathParts.some((part) =>
        ['clients', 'members', 'webhooks', 'deliveries', 'refunds', 'batches'].includes(part),
      )
    ) {
      return delayed([] as T)
    }
    if (pathname?.startsWith('/api/v1/admin/points/')) {
      return delayed({ balance: 0, items: [], total: 0, page: pageNumber, pageSize } as T)
    }
    if (pathname?.startsWith('/api/v1/admin/')) {
      return delayed(page([], pageNumber, pageSize) as T)
    }
    return delayed([] as T)
  }

  requireUser()
  return delayed({} as T)
}
