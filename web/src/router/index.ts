import { createRouter, createWebHistory } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

const router = createRouter({
  history: createWebHistory(),
  routes: [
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
      path: '/forgot-password',
      name: 'forgot-password',
      component: () => import('@/views/auth/ForgotPasswordView.vue'),
      meta: { public: true },
    },
    {
      path: '/reset-password',
      name: 'reset-password',
      component: () => import('@/views/auth/ResetPasswordView.vue'),
      meta: { public: true },
    },
    {
      path: '/verify-email',
      name: 'verify-email',
      component: () => import('@/views/auth/VerifyEmailView.vue'),
      meta: { public: true },
    },
    {
      path: '/change-password',
      name: 'change-password',
      component: () => import('@/views/auth/ChangePasswordView.vue'),
    },
    {
      path: '/',
      component: () => import('@/layouts/WorkspaceLayout.vue'),
      children: [
        { path: '', redirect: '/me' },
        {
          path: 'me',
          name: 'profile',
          component: () => import('@/views/account/ProfileView.vue'),
        },
        {
          path: 'security',
          name: 'security',
          component: () => import('@/views/account/SecurityView.vue'),
        },
        {
          path: 'sessions',
          name: 'sessions',
          component: () => import('@/views/account/SessionsView.vue'),
        },
        {
          path: 'apps',
          name: 'stopped-apps',
          component: () => import('@/views/account/StoppedAppsView.vue'),
        },
        {
          path: 'developer',
          meta: { developer: true },
          children: [
            { path: '', redirect: '/developer/apps' },
            {
              path: 'apps',
              name: 'developer-apps',
              component: () => import('@/views/developer/DeveloperConsoleView.vue'),
            },
            {
              path: 'guide',
              name: 'developer-guide',
              component: () => import('@/views/developer/DeveloperGuideView.vue'),
            },
          ],
        },
        {
          path: 'admin',
          meta: { admin: true },
          children: [
            { path: '', redirect: '/admin/apps' },
            { path: 'dashboard', redirect: '/admin/apps' },
            { path: 'users', name: 'admin-users', component: () => import('@/views/admin/UsersView.vue') },
            { path: 'apps', name: 'admin-apps', component: () => import('@/views/admin/AppsView.vue') },
            {
              path: 'members',
              redirect: (to) => ({
                name: 'admin-apps',
                query: { ...to.query, tab: 'members' },
              }),
            },
            {
              path: 'clients',
              redirect: (to) => ({
                name: 'admin-apps',
                query: { ...to.query, tab: 'clients' },
              }),
            },
            { path: 'invites', name: 'admin-invites', component: () => import('@/views/admin/InvitesView.vue') },
            { path: 'audit', name: 'admin-audit', component: () => import('@/views/admin/AuditView.vue') },
            { path: 'settings', name: 'admin-settings', component: () => import('@/views/admin/SettingsView.vue') },
          ],
        },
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

  if (to.meta.developer) {
    if (auth.isAdmin) {
      return { name: 'admin-apps' }
    }
    if (auth.user.role !== 'DEVELOPER') {
      return { name: 'profile' }
    }
  }

  return true
})

export default router
