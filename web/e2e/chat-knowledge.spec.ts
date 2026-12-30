import { expect, test } from '@playwright/test'

test('网页聊天按角色管理知识文档和人物关系', async ({ page }) => {
  await page.addInitScript(() => {
    localStorage.setItem('token', 'demo-only')
    localStorage.setItem('userInfo', JSON.stringify({ name: '演示用户', userId: 1 }))
    localStorage.setItem('permissions', JSON.stringify([
      { permissionKey: 'system:chat' }, { permissionKey: 'system:chat:api:stream' },
    ]))
  })
  let uploaded = false
  let forgotten = false
  await page.route('**/api/**', async route => {
    const path = new URL(route.request().url()).pathname
    const method = route.request().method()
    let data: unknown = { list: [], total: 0 }
    if (path === '/api/user/checkToken') data = null
    if (path === '/api/role') data = { list: [{ roleId: 7, roleName: '演示助手', isDefault: '1' }], total: 1 }
    if (path === '/api/memory/7/documents') {
      if (method === 'POST') uploaded = true
      data = uploaded ? [{ documentId: '3', name: 'manual.md' }] : []
    }
    if (path === '/api/memory/7/facts') {
      data = [{ messageId: '5', text: '小红是我的姐姐', edge: { from: '我', relation: '姐姐', to: '小红' } }]
    }
    if (path === '/api/memory/7/facts/5' && method === 'DELETE') {
      forgotten = true
      data = 1
    }
    return route.fulfill({ json: { code: 200, data, message: 'OK' } })
  })
  await page.goto('/chat')
  await page.getByRole('button', { name: '记忆与知识库' }).click()
  const edge = page.getByText('我 → 姐姐 → 小红')
  await expect(edge).toBeVisible()
  await page.locator('input[type=file][accept*=pdf]').setInputFiles({
    name: 'manual.md', mimeType: 'text/markdown', buffer: Buffer.from('测试文档'),
  })
  await expect(page.getByText('manual.md')).toBeVisible()
  await page.getByRole('button', { name: '取消记忆' }).click()
  await page.locator('.ant-modal-confirm-btns button').last().click()
  await expect(edge).toBeHidden()
  expect(forgotten).toBe(true)
})
