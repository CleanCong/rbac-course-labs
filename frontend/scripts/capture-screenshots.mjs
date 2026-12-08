/**
 * 生成页面验收截图（Edge, 1440×900，共 12 张）
 */
import { chromium } from 'playwright-core'
import { mkdirSync } from 'node:fs'

const BASE = 'http://127.0.0.1:5178'
const DIR = 'screenshots/acceptance'
mkdirSync(DIR, { recursive: true })

const browser = await chromium.launch({
  channel: 'msedge',
  headless: true,
  args: ['--no-sandbox', '--disable-dev-shm-usage']
})
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })

const shots = []

try {
  /* 1. 登录页 */
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(900)
  shots.push(['01-login.png', `${DIR}/01-login.png`])
  await page.screenshot({ path: `${DIR}/01-login.png` })

  /* 2. 登录错误态 */
  await page.fill('input[id="username"]', 'wrong')
  await page.fill('input[id="password"]', 'wrong-pass')
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForTimeout(1000)
  await page.screenshot({ path: `${DIR}/02-login-error.png` })
  shots.push(['02-login-error.png', `${DIR}/02-login-error.png`])

  /* 3. 用户管理 */
  await page.fill('input[id="username"]', 'admin')
  await page.fill('input[id="password"]', 'admin123')
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForURL(/\/users/, { timeout: 15000 })
  await page.waitForSelector('.user-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(1000)
  await page.screenshot({ path: `${DIR}/03-users.png` })
  shots.push(['03-users.png', `${DIR}/03-users.png`])

  /* 4. 新增用户弹窗 */
  await page.getByRole('button', { name: '新增用户' }).click()
  await page.waitForTimeout(800)
  await page.screenshot({ path: `${DIR}/04-user-create-dialog.png` })
  shots.push(['04-user-create-dialog.png', `${DIR}/04-user-create-dialog.png`])
  await page.getByRole('button', { name: '取消' }).first().click()
  await page.waitForTimeout(500)

  /* 5. 角色管理 */
  await page.goto(`${BASE}/roles`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.role-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(800)
  await page.screenshot({ path: `${DIR}/05-roles.png` })
  shots.push(['05-roles.png', `${DIR}/05-roles.png`])

  /* 6. 分配权限（权限树全展开 + 半选） */
  await page.getByRole('button', { name: '分配权限' }).nth(1).click()
  await page.waitForTimeout(1400)
  await page.screenshot({ path: `${DIR}/06-assign-permission.png` })
  shots.push(['06-assign-permission.png', `${DIR}/06-assign-permission.png`])
  await page.getByRole('button', { name: '取消' }).first().click()
  await page.waitForTimeout(500)

  /* 7. 审计日志 */
  await page.goto(`${BASE}/audit`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.audit-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(1000)
  await page.screenshot({ path: `${DIR}/07-audit.png` })
  shots.push(['07-audit.png', `${DIR}/07-audit.png`])

  /* 8. 日志详情 */
  await page.getByRole('button', { name: '查看详情' }).first().click()
  await page.waitForTimeout(900)
  await page.screenshot({ path: `${DIR}/08-audit-detail.png` })
  shots.push(['08-audit-detail.png', `${DIR}/08-audit-detail.png`])
  await page.getByRole('button', { name: '关闭', exact: true }).click()
  await page.waitForTimeout(500)

  /* 9. User Menu 展开 */
  await page.locator('.user-menu__trigger').click()
  await page.waitForTimeout(600)
  await page.screenshot({ path: `${DIR}/09-user-menu.png` })
  shots.push(['09-user-menu.png', `${DIR}/09-user-menu.png`])

  /* 11. 权限树页 */
  await page.goto(`${BASE}/permissions`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.perm-tree .el-tree-node', { timeout: 20000 })
  await page.waitForTimeout(800)
  await page.screenshot({ path: `${DIR}/11-permission-tree.png` })
  shots.push(['11-permission-tree.png', `${DIR}/11-permission-tree.png`])

  /* 10. 无权限（viewer） */
  await page.evaluate(() => localStorage.clear())
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(600)
  await page.fill('input[id="username"]', 'viewer')
  await page.fill('input[id="password"]', 'viewer123')
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForURL(/\/users/, { timeout: 15000 })
  await page.waitForSelector('.user-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(900)
  await page.screenshot({ path: `${DIR}/10-permission-disabled.png` })
  shots.push(['10-permission-disabled.png', `${DIR}/10-permission-disabled.png`])

  /* 12. 路由守卫：auditor 访问 /users 被挡回概览 */
  await page.evaluate(() => localStorage.clear())
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(600)
  await page.fill('input[id="username"]', 'auditor')
  await page.fill('input[id="password"]', 'auditor123')
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForURL(/\/audit/, { timeout: 15000 })
  await page.goto(`${BASE}/users`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(900)
  await page.screenshot({ path: `${DIR}/12-guard-redirect.png` })
  shots.push(['12-guard-redirect.png', `${DIR}/12-guard-redirect.png`])
} catch (e) {
  console.error('ERROR:', e.message)
} finally {
  await browser.close()
}

console.log(JSON.stringify({ captured: shots.length, files: shots.map((s) => s[1]) }, null, 2))
