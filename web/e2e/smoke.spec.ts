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
