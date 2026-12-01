import { test, expect } from '@playwright/test'
import { publishSchedule, post, findScheduleRow } from './scheduleFixture'
import { login } from './helpers'
async function originalPaid(page: import('@playwright/test').Page) {
  const fixture = await publishSchedule(page, 2000)
  await page.locator('.profile').click()
  await login(page)
  const order = await post(page, '/patient/payment-orders', {
    slotId: fixture.slots[0].id,
    requestKey: crypto.randomUUID(),
  })
  const paid = await post(page, `/patient/payment-orders/${order.id}/mock-pay`, { consent: true })
  return { ...fixture, paid }
}
test('收费候补保留转订单并支付后确认', async ({ page }) => {
  const { name, paid } = await originalPaid(page)
  const patient = await post(page, '/patient/profiles', {
    name: `收费候补家属${Date.now()}`,
    relationship: 'OTHER',
    consent: true,
  })
  await page.reload()
  const row = await findScheduleRow(page, name)
  await row.getByRole('button', { name: '选择时段' }).click()
  await page.getByRole('combobox', { name: '候补就诊人' }).selectOption(String(patient.id))
  const joined = page.waitForResponse(
    (r) => r.url().endsWith('/api/patient/waitlist') && r.request().method() === 'POST',
  )
  await page.getByRole('button', { name: '09:00—09:30 加入候补' }).click()
  const response = await joined
  expect(response.ok()).toBeTruthy()
  const entry = await response.json()
  await expect(page.getByRole('heading', { name: '候补与消息', exact: true })).toBeVisible()
  const waiting = page.locator('.wait-row').filter({ hasText: `候补 #${entry.id} ·` })
  await post(page, `/patient/appointments/${paid.appointmentId}/cancel`, {})
  await expect(waiting).toContainText('待确认', { timeout: 15000 })
  page.once('dialog', (d) => d.accept())
  await waiting.getByRole('button', { name: '确认候补' }).click()
  await expect(page.getByRole('heading', { name: '支付订单', exact: true })).toBeVisible()
  const order = page.locator('.payment-row').filter({ hasText: patient.name })
  await expect(order).toContainText('待支付')
  page.once('dialog', (d) => d.accept())
  await order.getByRole('button', { name: '模拟支付', exact: true }).click()
  await expect(order).toContainText('已支付')
  await page.getByRole('button', { name: '候补与消息', exact: true }).click()
  await expect(waiting).toContainText('已确认')
})
test('收费替诊建议创建关联订单并完成改约', async ({ page }) => {
  const { schedule, replacement, paid } = await originalPaid(page)
  await page.locator('.profile').click()
  await login(page, 'admin')
  const job = await post(page, `/admin/schedules/${schedule.id}/change`, {
    kind: 'SUBSTITUTE',
    replacementDoctorId: replacement.id,
    reason: '虚构收费替诊',
  })
  await post(page, `/admin/changes/${job.id}/process`, undefined)
  await page.locator('.profile').click()
  await login(page)
  await page.getByRole('button', { name: '变更通知', exact: true }).click()
  const item = page.locator('.change-record').filter({ hasText: `原预约 #${paid.appointmentId} ·` })
  await item.getByRole('button', { name: '查看建议并选择时段' }).click()
  await expect(page.locator('.modal')).toContainText('模拟改约费 ¥20.00')
  const select = page.getByRole('combobox', { name: '新就诊时段' })
  const value = await select.locator('option').nth(1).getAttribute('value')
  await select.selectOption(value!)
  await page.getByRole('checkbox').check()
  await page.getByRole('button', { name: '确认改约', exact: true }).click()
  await expect(page.getByRole('heading', { name: '支付订单', exact: true })).toBeVisible()
  const order = page.locator('.payment-row').filter({ hasText: replacement.name })
  await expect(order).toContainText('待支付')
  page.once('dialog', (d) => d.accept())
  await order.getByRole('button', { name: '模拟支付', exact: true }).click()
  await expect(order).toContainText('已支付')
  await page.getByRole('button', { name: '变更通知', exact: true }).click()
  await expect(item).toContainText('已确认改约')
  await expect(item).toContainText('新预约 #')
  await page.setViewportSize({ width: 390, height: 844 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy()
  await page.screenshot({ path: test.info().outputPath('paid-change-mobile.png'), fullPage: true })
})
