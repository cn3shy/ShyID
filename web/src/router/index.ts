import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', redirect: '/me' },
    {
      path: '/login',
      name: 'login',
      component: () => import('@/views/auth/LoginView.vue'),
      meta: { public: true },
    },
    {
      path: '/register',
      name: 'register',
      component: () => import('@/views/auth/RegisterView.vue'),
      meta: { public: true },
    },
    {
      path: '/change-password',
      name: 'change-password',
      component: () => import('@/views/auth/ChangePasswordView.vue'),
    },
    {
      path: '/me',
      name: 'profile',
      component: () => import('@/views/account/ProfileView.vue'),
    },
    {
      path: '/points',
      name: 'points',
      component: () => import('@/views/account/PointsView.vue'),
    },
    {
      path: '/vip',
      name: 'vip',
      component: () => import('@/views/account/VipView.vue'),
    },
    {
      path: '/security',
      name: 'security',
      component: () => import('@/views/account/SecurityView.vue'),
    },
    {
      path: '/sessions',
      name: 'sessions',
      component: () => import('@/views/account/SessionsView.vue'),
    },
    {
      path: '/apps',
      name: 'stopped-apps',
      component: () => import('@/views/account/StoppedAppsView.vue'),
    },
    {
      path: '/docks/:dockNo',
      name: 'dock-verify',
      component: () => import('@/views/DockView.vue'),
      meta: { public: true },
    },
    {
      path: '/admin',
      component: () => import('@/views/admin/AdminLayout.vue'),
      meta: { admin: true },
      children: [
        { path: '', redirect: '/admin/dashboard' },
        { path: 'dashboard', name: 'admin-dashboard', component: () => import('@/views/admin/DashboardView.vue') },
        { path: 'users', name: 'admin-users', component: () => import('@/views/admin/UsersView.vue') },
        { path: 'points', name: 'admin-points', component: () => import('@/views/admin/PointsAdminView.vue') },
        { path: 'vip', name: 'admin-vip', component: () => import('@/views/admin/VipAdminView.vue') },
        { path: 'orders', name: 'admin-orders', component: () => import('@/views/admin/PaymentAdminView.vue') },
        { path: 'cards', name: 'admin-cards', component: () => import('@/views/admin/CardsView.vue') },
        { path: 'webhooks', name: 'admin-webhooks', component: () => import('@/views/admin/WebhooksView.vue') },
        { path: 'apps', name: 'admin-apps', component: () => import('@/views/admin/AppsView.vue') },
        { path: 'members', name: 'admin-members', component: () => import('@/views/admin/MembersView.vue') },
        { path: 'clients', name: 'admin-clients', component: () => import('@/views/admin/AppClientsView.vue') },
        { path: 'invites', name: 'admin-invites', component: () => import('@/views/admin/InvitesView.vue') },
        { path: 'audit', name: 'admin-audit', component: () => import('@/views/admin/AuditView.vue') },
        { path: 'settings', name: 'admin-settings', component: () => import('@/views/admin/SettingsView.vue') },
      ],
    },
    {
      path: '/:pathMatch(.*)*',
      name: 'not-found',
      component: () => import('@/views/NotFoundView.vue'),
      meta: { public: true },
    },
  ],
})

function safeRedirect(value: unknown): string | null {
  if (typeof value !== 'string' || !value.startsWith('/') || value.startsWith('//')) {
    return null
  }
  return value
}

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  if (!auth.loaded) {
    try {
      await auth.loadMe()
    } catch {
      // Treat an unavailable API as unauthenticated; the form will surface errors.
    }
  }

  if (to.meta.public) {
    if (auth.user && (to.name === 'login' || to.name === 'register')) {
      return safeRedirect(to.query.redirect) ?? '/me'
    }
    return true
  }

  if (!auth.user) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }

  if (auth.user.mustChangePassword && to.name !== 'change-password') {
    return { name: 'change-password' }
  }

  if (to.meta.admin && !auth.isAdmin) {
    return { name: 'profile' }
  }

  return true
})

export default router
