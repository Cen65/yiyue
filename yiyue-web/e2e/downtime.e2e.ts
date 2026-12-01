import { test, expect } from '@playwright/test'
import { publishSchedule, post } from './scheduleFixture'
test('不可用窗口阻止排班，取消后恢复并保留审计', async ({ page }) => {
  const { schedule, replacement } = await publishSchedule(page)
  const name = `维护设备${Date.now()}`
  const resource = await post(page, '/admin/resources', {
    campusId: schedule.campusId,
    kind: 'EQUIPMENT',
    name,
    enabled: true,
  })
  await page.getByRole('button', { name: '诊室与设备', exact: true }).click()
  const row = page.locator('.resource-item').filter({ hasText: name })
  await row.getByRole('button', { name: '不可用时段', exact: true }).click()
  await row.getByLabel('不可用开始').fill(schedule.startAt.slice(0, 16))
  await row.getByLabel('不可用结束').fill(schedule.endAt.slice(0, 16))
  await row.getByLabel('不可用原因').fill('虚构设备维护')
  await row.getByRole('button', { name: '登记不可用时段' }).click()
  await expect(row.locator('.downtime-panel article')).toContainText('虚构设备维护')
  const csrf = await (await page.request.get('/api/auth/csrf')).json()
  const draft = {
    campusId: schedule.campusId,
    departmentId: schedule.departmentId,
    doctorId: replacement.id,
    startAt: schedule.startAt,
    endAt: schedule.endAt,
    slotMinutes: 30,
    capacity: 1,
    resourceIds: [resource.id],
  }
  const rejected = await page.request.post('/api/admin/schedules', {
    data: draft,
    headers: { [csrf.headerName]: csrf.token },
  })
  expect(rejected.status()).toBe(409)
  await page.setViewportSize({ width: 390, height: 844 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy()
  await page.screenshot({ path: test.info().outputPath('downtime-mobile.png'), fullPage: true })
  page.once('dialog', (d) => d.accept())
  await row.getByRole('button', { name: '取消不可用时段', exact: true }).click()
  await expect(row.locator('.downtime-panel article')).toContainText('已取消')
  await post(page, '/admin/schedules', draft)
  const events = await (
    await page.request.get('/api/admin/audit-events?action=RESOURCE_DOWNTIME_CANCEL')
  ).json()
  expect(events.records.length).toBeGreaterThan(0)
})
