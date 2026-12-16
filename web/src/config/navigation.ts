import type { Role } from '@/api/types'

export interface WorkspaceNavItem {
  path: string
  label: string
}

export interface WorkspaceNavGroup {
  id: 'identity' | 'developer' | 'admin'
  label: string
  items: WorkspaceNavItem[]
}

const identityGroup: WorkspaceNavGroup = {
  id: 'identity',
  label: '身份',
  items: [
    { path: '/me', label: '我的 ShyID' },
    { path: '/security', label: '安全' },
    { path: '/sessions', label: '登录设备' },
    { path: '/apps', label: '授权应用' },
  ],
}

const developerGroup: WorkspaceNavGroup = {
  id: 'developer',
  label: '开发',
  items: [{ path: '/developer/apps', label: '我的应用' }],
}

const adminGroup: WorkspaceNavGroup = {
  id: 'admin',
  label: '管理',
  items: [
    { path: '/admin/dashboard', label: '概览' },
    { path: '/admin/users', label: '用户' },
    { path: '/admin/apps', label: '应用' },
    { path: '/admin/members', label: '成员' },
    { path: '/admin/clients', label: '客户端' },
    { path: '/admin/invites', label: '邀请码' },
    { path: '/admin/audit', label: '审计' },
    { path: '/admin/settings', label: '设置' },
  ],
}

export function workspaceNavigation(isAdmin: boolean, role?: Role): WorkspaceNavGroup[] {
  if (isAdmin) {
    return [identityGroup, adminGroup]
  }
  if (role === 'DEVELOPER') {
    return [identityGroup, developerGroup]
  }
  return [identityGroup]
}

export function workspaceHome(isAdmin: boolean, role?: Role): string {
  if (isAdmin) {
    return '/admin/dashboard'
  }
  if (role === 'DEVELOPER') {
    return '/developer/apps'
  }
  return '/me'
}
