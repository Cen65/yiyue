import { test, expect } from '@playwright/test'
import { login } from './helpers'
import { post } from './scheduleFixture'
test('管理员检索真实审计记录，患者无任务权限', async ({ page }) => {
  await login(page, 'admin')
  const catalog = await (await page.request.get('/api/catalog')).json()
  const resource = await post(page, '/admin/resources', {
    campusId: catalog.campuses[0].id,
    kind: 'ROOM',
    name: `审计验证${Date.now()}`,
    enabled: true,
  })
  await page.getByRole('button', { name: '任务与审计', exact: true }).click()
  await page.getByRole('button', { name: '审计日志', exact: true }).click()
  await page.getByLabel('动作', { exact: true }).fill('RESOURCE_SAVE')
  await page.getByLabel('目标ID', { exact: true }).fill(String(resource.id))
  await page.getByRole('button', { name: '查询审计' }).click()
  await expect(page.locator('.audit-row')).toHaveCount(1)
  await expect(page.locator('.audit-row')).toContainText(`目标 #${resource.id}`)
  await page.setViewportSize({ width: 390, height: 844 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy()
  await page.screenshot({ path: test.info().outputPath('audit-mobile.png'), fullPage: true })
  await page.locator('.profile').click()
  await login(page)
  await expect(page.getByRole('button', { name: '任务与审计', exact: true })).toHaveCount(0)
  expect((await page.request.get('/api/admin/tasks?kind=NOTIFICATION')).status()).toBe(403)
})
test('任务暂停、人工重试与执行记录页面', async ({ page }) => {
  // 界面使用明确故障快照测试桩；真实故障事务、恢复和权限由集成测试覆盖。
  let retried = false
  await page.route('**/api/admin/tasks?*', (route) =>
    route.fulfill({
      json: {
        records: [
          {
            id: 901,
            kind: 'NOTIFICATION',
            status: retried ? 'PENDING' : 'PAUSED',
            attempts: retried ? 0 : 3,
            lastError: retried ? null : '执行失败，请核对任务及服务日志',
            createdAt: '2026-11-30T10:00:00',
          },
        ],
        total: 1,
        current: 1,
      },
    }),
  )
  await page.route('**/api/admin/tasks/NOTIFICATION/901/retry', (route) => {
    retried = true
    return route.fulfill({ status: 200, body: '' })
  })
  await page.route('**/api/admin/tasks/NOTIFICATION/901/history?*', (route) =>
    route.fulfill({
      json: {
        records: [
          {
            id: 1,
            actorId: 1,
            action: 'TASK_NOTIFICATION_FAILED',
            targetId: 901,
            createdAt: '2026-11-30T10:00:00',
          },
        ],
        total: 1,
        current: 1,
      },
    }),
  )
  await login(page, 'admin')
  await page.getByRole('button', { name: '任务与审计', exact: true }).click()
  await expect(page.locator('.task-row')).toContainText('已暂停')
  await page.getByRole('button', { name: '执行记录' }).click()
  await expect(page.locator('.modal')).toContainText('TASK_NOTIFICATION_FAILED')
  await page.getByRole('button', { name: '关闭执行记录' }).click()
  page.once('dialog', (d) => d.accept())
  await page.getByRole('button', { name: '安排重试', exact: true }).click()
  await expect(page.getByRole('status')).toContainText('已安排后台重试')
  await expect(page.locator('.task-row')).toContainText('待处理')
  await expect(page.getByRole('button', { name: '安排重试', exact: true })).toHaveCount(0)
})
