import { test, expect } from '@playwright/test'
import { login } from './helpers'
import { publishSchedule } from './scheduleFixture'

test('真实排班日历与管理员运行诊断', async ({ page }) => {
  const { name, schedule } = await publishSchedule(page)
  // 新建档案后重新加载科室目录，模拟管理员回到日历页面。
  await page.reload()
  await page.getByRole('button', { name: '调度日历', exact: true }).click()
  await page.getByLabel('起始日期（7天）').fill(schedule.startAt.slice(0, 10))
  await page.getByRole('button', { name: '查询日历', exact: true }).click()
  const card = page.locator('.calendar-card').filter({ hasText: name })
  for (let i = 0; i < 100 && !(await card.count()); i++) {
    const next = page.getByRole('button', { name: '下一页', exact: true })
    await expect(page.getByRole('button', { name: '查询日历', exact: true })).toBeEnabled()
    if (await next.isDisabled()) break
    await Promise.all([
      page.waitForResponse((r) => r.url().includes('/api/admin/schedule-calendar?')),
      next.click(),
    ])
  }
  await expect(page.locator('.calendar-card').filter({ hasText: name })).toHaveCount(1)
  await page.getByRole('button', { name: '资源占用日历', exact: true }).click()
  await expect(page.locator('.calendar-panel')).toContainText('本页无记录')
  await page.setViewportSize({ width: 390, height: 844 })
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy()
  await page.screenshot({ path: test.info().outputPath('calendar-mobile.png'), fullPage: true })
  await page.getByRole('button', { name: '运行诊断', exact: true }).click()
  await expect(page.locator('.metrics')).toContainText('连接池活跃')
  await expect(page.locator('.timing-row').first()).toContainText('com.yiyue.mapper.')
  await page.screenshot({ path: test.info().outputPath('diagnostics-mobile.png'), fullPage: true })
  await page.locator('.profile').click()
  await login(page)
  expect((await page.request.get('/api/admin/diagnostics')).status()).toBe(403)
  expect(
    (await page.request.get('/api/admin/schedule-calendar?from=2026-11-30&to=2026-12-07')).status(),
  ).toBe(403)
})
