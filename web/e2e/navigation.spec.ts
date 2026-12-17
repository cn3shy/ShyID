import { expect, test } from '@playwright/test'

function user(role: 'OWNER' | 'DEVELOPER' | 'USER') {
  return {
    id: `00000000-0000-0000-0000-00000000000${role.length}`,
    username: role.toLowerCase(),
    displayName: `${role} 用户`,
    avatarUrl: null,
    bio: null,
    role,
    mustChangePassword: false,
  }
}

test('role navigation stays inside one unified sidebar', async ({ page }) => {
  let currentUser = user('USER')

  await page.route('**/api/v1/me', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify(currentUser),
    }),
  )

  await page.goto('/me')
  const navigation = page.getByRole('navigation', { name: '主导航' })

  await expect(navigation).toBeVisible()
  await expect(navigation.getByRole('link')).toHaveText([
    '我的 ShyID',
    '安全',
    '登录设备',
    '授权应用',
  ])
  await expect(page.getByRole('link', { name: '开发者工作台' })).toHaveCount(0)
  await expect(page.getByRole('link', { name: '管理台' })).toHaveCount(0)

  currentUser = user('DEVELOPER')
  await page.reload()
  await expect(navigation.getByText('开发', { exact: true })).toBeVisible()
  await expect(navigation.getByRole('link', { name: '我的应用' })).toBeVisible()
  await expect(navigation.getByRole('link', { name: '接入指南' })).toBeVisible()
  await expect(navigation.getByRole('link', { name: '概览' })).toHaveCount(0)

  await navigation.getByRole('link', { name: '接入指南' }).click()
  await expect(page.getByRole('heading', { name: '接入指南' })).toBeVisible()
  await expect(page.getByRole('heading', { name: '1. 先记住这 6 句话' })).toBeVisible()

  currentUser = user('OWNER')
  await page.goto('/admin/apps')
  await expect(navigation.getByText('管理', { exact: true })).toBeVisible()
  await expect(navigation.getByRole('link', { name: '用户' })).toBeVisible()
  await expect(navigation.getByRole('link', { name: '应用', exact: true })).toBeVisible()
  await expect(navigation.getByRole('link', { name: '邀请码' })).toBeVisible()
  await expect(navigation.getByRole('link', { name: '审计' })).toBeVisible()
  await expect(navigation.getByRole('link', { name: '设置' })).toBeVisible()
  await expect(navigation.getByRole('link', { name: '概览' })).toHaveCount(0)
  await expect(navigation.getByRole('link', { name: '成员' })).toHaveCount(0)
  await expect(navigation.getByRole('link', { name: '客户端' })).toHaveCount(0)
  await expect(navigation.getByText('开发', { exact: true })).toHaveCount(0)
  await expect(navigation.getByRole('link', { name: '我的应用' })).toHaveCount(0)
})
