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
  await expect(navigation.getByRole('link', { name: '概览' })).toHaveCount(0)

  currentUser = user('OWNER')
  await page.reload()
  await expect(navigation.getByText('管理', { exact: true })).toBeVisible()
  await expect(navigation.getByRole('link', { name: '概览' })).toBeVisible()
  await expect(navigation.getByText('开发', { exact: true })).toHaveCount(0)
  await expect(navigation.getByRole('link', { name: '我的应用' })).toHaveCount(0)
})
