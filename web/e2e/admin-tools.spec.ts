import { expect, test } from '@playwright/test'

const owner = {
  id: '00000000-0000-0000-0000-000000000001',
  username: 'owner',
  displayName: 'Owner',
  avatarUrl: null,
  bio: null,
  role: 'OWNER',
  mustChangePassword: false,
}

test('legacy member and client links open the unified app workspace', async ({ page }) => {
  await page.route('**/api/v1/me', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(owner) }),
  )
  await page.route('**/api/v1/oauth-scopes', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: '[]' }),
  )
  await page.route('**/api/v1/admin/users**', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ items: [], total: 0, page: 1, pageSize: 30 }),
    }),
  )
  await page.route('**/api/v1/admin/**', (route) => {
    const path = new URL(route.request().url()).pathname
    let body: unknown = {}
    if (path === '/api/v1/admin/apps') {
      body = [{
        id: 'demo',
        name: '演示应用',
        description: '统一工作台',
        logoUrl: null,
        homepageUrl: null,
        ownerUserId: 'dev-1',
        ownerUsername: 'alice',
        ownerDisplayName: 'Alice Chen',
        status: 'ACTIVE',
        openLogin: false,
        createdAt: '2026-12-17T00:00:00Z',
      }]
    } else if (path.endsWith('/clients')) {
      body = [{ clientId: 'shyid-demo', clientName: '演示客户端', kind: 'WEB', enabled: true, scopes: ['openid'], redirectUris: ['https://example.com/callback'], clientSecret: null }]
    } else if (path.endsWith('/members')) {
      body = [{ id: 1, appId: 'demo', userId: 'user-1', username: 'bob', status: 'ACTIVE', createdAt: '2026-12-17T00:00:00Z' }]
    } else if (path.endsWith('/join-requests')) {
      body = []
    }
    return route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(body) })
  })

  await page.goto('/admin/members?appId=demo')
  await expect(page).toHaveURL(/\/admin\/apps\?.*appId=demo.*tab=members/)
  await expect(page.getByRole('heading', { name: '应用', exact: true })).toBeVisible()
  await expect(page.getByText('Alice Chen @alice')).toBeVisible()
  await expect(page.getByRole('button', { name: '添加成员' })).toBeVisible()
  await expect(page.getByText('成员授权制').first()).toBeVisible()
  await expect(page.getByRole('button', { name: '更改归属' })).toBeVisible()

  await page.goto('/admin/clients?appId=demo')
  await expect(page).toHaveURL(/\/admin\/apps\?.*appId=demo.*tab=clients/)
  await expect(page.getByRole('button', { name: '创建客户端' })).toBeVisible()
})

test('audit search keeps filters and expands structured detail', async ({ page }) => {
  const searches: string[] = []
  await page.route('**/api/v1/me', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(owner) }),
  )
  await page.route('**/api/v1/admin/audit**', (route) => {
    const url = new URL(route.request().url())
    searches.push(url.search)
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({
        items: [{
          id: 7,
          actorUserId: 'actor-7',
          actorUsername: 'alice',
          actorDisplayName: 'Alice Chen',
          action: 'app.updated',
          targetType: 'APP',
          targetId: 'demo',
          detail: '{"status":"ACTIVE"}',
          ipHash: null,
          createdAt: '2026-12-17T10:00:00Z',
        }],
        total: 1,
        page: 1,
        pageSize: 50,
      }),
    })
  })

  await page.goto('/admin/audit')
  await expect(page.getByText('Alice Chen')).toBeVisible()
  await page.getByPlaceholder('动作 / 对象 / 操作者').fill('alice')
  await page.getByRole('button', { name: '搜索' }).click()
  await expect.poll(() => searches.at(-1)).toContain('query=alice')

  await page.locator('.el-table__expand-icon').first().click()
  await expect(page.locator('.audit-detail pre')).toContainText('"status": "ACTIVE"')
})

test('settings uses typed controls and saves JSON values', async ({ page }) => {
  let savedBody: Array<{ key: string; valueJson: string }> = []
  await page.route('**/api/v1/me', (route) =>
    route.fulfill({ status: 200, contentType: 'application/json', body: JSON.stringify(owner) }),
  )
  await page.route('**/api/v1/csrf', (route) =>
    route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify({ headerName: 'X-CSRF-TOKEN', parameterName: '_csrf', token: 'test' }),
    }),
  )
  await page.route('**/api/v1/admin/settings', async (route) => {
    if (route.request().method() === 'PATCH') {
      savedBody = route.request().postDataJSON()
      await route.fulfill({
        status: 200,
        contentType: 'application/json',
        body: JSON.stringify(savedBody),
      })
      return
    }
    await route.fulfill({
      status: 200,
      contentType: 'application/json',
      body: JSON.stringify([
        { key: 'registration.mode', valueJson: '"INVITE_ONLY"' },
        { key: 'mfa.adminRequired', valueJson: 'false' },
      ]),
    })
  })

  await page.goto('/admin/settings')
  await expect(page.getByRole('heading', { name: '第三方身份自动注册' })).toBeVisible()
  await expect(page.getByText('尚未接入')).toBeVisible()
  await expect(page.getByRole('switch')).toBeDisabled()

  await page.locator('.settings-card .el-select').click()
  await page.getByText('允许自动创建 ShyID', { exact: true }).last().click()
  await page.getByRole('button', { name: '保存设置' }).click()
  await expect.poll(() => savedBody).toEqual([
    { key: 'registration.mode', valueJson: '"OPEN"' },
    { key: 'mfa.adminRequired', valueJson: 'false' },
  ])
})
