import { expect, test } from '@playwright/test'

test('login page renders and surfaces invalid credentials', async ({ page }) => {
  await page.goto('/login')

  await expect(page.getByRole('heading', { name: '登录 ShyID' })).toBeVisible()
  await expect(page.getByText('每个 Shy，')).toBeVisible()
  await expect(page.getByRole('link', { name: '用邀请码注册' })).toBeVisible()

  await page.getByLabel('用户名').fill(`nobody${Date.now()}`)
  await page.getByLabel('密码').fill('WrongPassword123')
  await page.getByRole('button', { name: '登录 ShyID' }).click()

  await expect(page.getByRole('alert')).toContainText('用户名或密码不正确')
})

test('demo BFF completes the ShyID login flow', async ({ page }) => {
  const password = process.env.SHYID_E2E_OWNER_PASSWORD ?? 'OwnerPass12345'

  await page.goto('http://localhost:3000/')
  await page.getByRole('link', { name: '使用 ShyID 登录' }).click()

  // The API redirects unauthenticated authorize requests to the SPA origin.
  await expect(page).toHaveURL(/\/login/)
  await page.getByLabel('用户名').fill('owner')
  await page.getByLabel('密码').fill(password)
  await page.getByRole('button', { name: '登录 ShyID' }).click()

  await page.waitForURL(
    (url) => url.pathname === '/oauth2/consent' || url.origin === 'http://localhost:3000',
    { timeout: 10_000 },
  )
  if (page.url().includes('/oauth2/consent')) {
    await page.getByRole('button', { name: '允许停靠' }).click()
  }

  await expect(page).toHaveURL(/localhost:3000\/$/)
  await expect(page.getByRole('heading', { name: '已使用 ShyID 登录' })).toBeVisible()
  await expect(page.getByText('app_id')).toBeVisible()
})

test('owner signs in and uses the unified role navigation', async ({ page }) => {
  const password = process.env.SHYID_E2E_OWNER_PASSWORD ?? 'OwnerPass12345'

  await page.goto('/login')
  await page.getByLabel('用户名').fill('owner')
  await page.getByLabel('密码').fill(password)
  await page.getByRole('button', { name: '登录 ShyID' }).click()

  await expect(page).toHaveURL(/\/me$/)
  await expect(page.getByRole('heading', { name: /^我的 ShyID ·/ })).toBeVisible()

  const navigation = page.getByRole('navigation', { name: '主导航' })
  await expect(navigation).toBeVisible()
  await expect(navigation.getByText('开发', { exact: true })).toHaveCount(0)
  await expect(navigation.getByRole('link', { name: '管理台' })).toHaveCount(0)
  await expect(navigation.getByRole('link', { name: '概览', exact: true })).toHaveCount(0)

  await navigation.getByRole('link', { name: '应用', exact: true }).click()
  await expect(page).toHaveURL(/\/admin\/apps/)
  await expect(page.getByRole('heading', { name: '应用', exact: true })).toBeVisible()

  await navigation.getByRole('link', { name: '用户', exact: true }).click()
  await expect(page).toHaveURL(/\/admin\/users$/)
  await expect(page.getByRole('heading', { name: 'Shy友（用户）' })).toBeVisible()
  await expect(page.getByRole('cell', { name: 'owner' }).first()).toBeVisible()
})
