/**
 * 真实接口联调验收（VITE_USE_MOCK=false）
 * -------------------------------------------------------------------------
 * 前置：
 *   1. 后端已启动：java -cp "target/classes;target/lib/*" com.rbac.web.WebServerMain sqlite 8080
 *   2. 前端已启动：VITE_USE_MOCK=false npm run dev -- --port 5180
 *
 * 覆盖：登录、用户/角色 CRUD、权限树、审计筛选与详情、无权限账号、路由守卫、401 失效。
 * 与 verify-full.mjs 的区别：这里没有 Mock，所有数据都经过 HTTP 与 SQLite。
 */
import { chromium } from 'playwright-core'

const BASE = 'http://127.0.0.1:5180'
const checks = []

function check(name, pass, actual, expected) {
  checks.push({ name, pass: Boolean(pass), actual, expected })
}

const browser = await chromium.launch({
  channel: 'msedge',
  headless: true,
  args: ['--no-sandbox', '--disable-dev-shm-usage']
})
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
page.on('pageerror', (e) => checks.push({ name: '页面异常', pass: false, actual: e.message, expected: '无' }))

async function login(username, password) {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.evaluate(() => localStorage.clear())
  await page.reload({ waitUntil: 'networkidle' })
  await page.waitForTimeout(400)
  await page.fill('input[id="username"]', username)
  await page.fill('input[id="password"]', password)
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForURL((url) => !url.pathname.includes('/login'), { timeout: 15000 })
  await page.waitForTimeout(900)
}

async function api(path, options = {}) {
  return page.evaluate(async ({ path, options }) => {
    const token = localStorage.getItem('rbac_token')
    const response = await fetch(`/api${path}`, {
      ...options,
      headers: {
        'Content-Type': 'application/json',
        ...(token ? { Authorization: `Bearer ${token}` } : {}),
        ...(options.headers || {})
      }
    })
    const body = await response.json().catch(() => null)
    return { status: response.status, body }
  }, { path, options })
}

try {
  /* 1. 登录与用户列表 */
  await login('admin', 'password')
  check('真实-管理员登录落地用户页', new URL(page.url()).pathname === '/users', page.url(), '/users')
  await page.waitForSelector('.user-table .el-table__row', { timeout: 20000 })
  const userRows = await page.locator('.user-table .el-table__row').count()
  check('真实-用户列表来自后端', userRows >= 3, userRows, '>=3')
  const menus = await page.locator('.menu-item__label').allInnerTexts()
  check('真实-管理员菜单完整', menus.length === 5, menus.join('|'), '5 项')

  /* 2. 用户新增与删除 */
  await page.getByRole('button', { name: '新增用户' }).click()
  await page.waitForTimeout(400)
  await page.fill('input[placeholder="请输入用户名"]', 'verify_real_user')
  await page.fill('input[placeholder="请输入邮箱"]', 'verify_real_user@example.com')
  const passwords = page.locator('.el-dialog input[type="password"]')
  await passwords.nth(0).fill('pass1234')
  await passwords.nth(1).fill('pass1234')
  await page.getByRole('button', { name: '创建用户' }).click()
  await page.waitForTimeout(1200)
  const createdRow = page.locator('.user-table .el-table__row', { hasText: 'verify_real_user' }).first()
  check('真实-新增用户落库', (await createdRow.count()) === 1, await createdRow.count(), 1)
  if (await createdRow.count()) {
    await createdRow.getByRole('button', { name: '删除' }).click()
    await page.waitForTimeout(400)
    await page.getByRole('button', { name: '确认删除' }).click()
    await page.waitForTimeout(1000)
  }
  check('真实-删除用户生效',
    (await page.locator('.user-table .el-table__row', { hasText: 'verify_real_user' }).count()) === 0,
    '0', '0')

  /* 3. 角色与权限树 */
  await page.goto(`${BASE}/roles`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.role-table .el-table__row', { timeout: 20000 })
  const roleRows = await page.locator('.role-table .el-table__row').count()
  check('真实-角色列表来自后端', roleRows >= 3, roleRows, '>=3')
  await page.getByRole('button', { name: '分配权限' }).first().click()
  await page.waitForTimeout(1200)
  const treeNodes = await page.locator('.permission-tree .el-tree-node').count()
  check('真实-权限树15节点', treeNodes === 15, treeNodes, 15)
  const checked = await page.locator('.permission-tree .el-checkbox.is-checked').count()
  check('真实-管理员权限全选', checked === 15, checked, 15)
  await page.getByRole('button', { name: '取消' }).first().click()
  await page.waitForTimeout(400)

  await page.goto(`${BASE}/permissions`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(900)
  check('真实-权限树页15节点',
    (await page.locator('.perm-tree .el-tree-node').count()) === 15,
    await page.locator('.perm-tree .el-tree-node').count(), 15)

  /* 4. 审计筛选与详情 */
  await page.goto(`${BASE}/audit`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(1200)
  const auditRows = await page.locator('.audit-table .el-table__row').count()
  check('真实-审计日志有数据', auditRows > 0, auditRows, '>0')
  await page.locator('.filter-select').first().click()
  await page.waitForTimeout(300)
  await page.locator('.el-select-dropdown__item', { hasText: '安全校验' }).first().click()
  await page.getByRole('button', { name: '查询' }).click()
  await page.waitForTimeout(900)
  const filteredRows = await page.locator('.audit-table .el-table__row').count()
  const actionTexts = await page.locator('.audit-table .el-table__row td:nth-child(4)').allInnerTexts()
  check('真实-审计按类型筛选', filteredRows > 0 && actionTexts.every((t) => t.includes('放行') || t.includes('拦截')),
    `${filteredRows}:${actionTexts[0]}`, '全部为安全校验')
  await page.getByRole('button', { name: '查看详情' }).first().click()
  await page.waitForTimeout(700)
  check('真实-审计详情字段', (await page.locator('.detail-row').count()) >= 8,
    await page.locator('.detail-row').count(), '>=8')
  await page.getByRole('button', { name: '关闭', exact: true }).click()
  await page.waitForTimeout(300)

  /* 5. 无权限账号 alice */
  await login('alice', 'password')
  await page.waitForSelector('.user-table .el-table__row', { timeout: 20000 })
  check('真实-只读账号新增按钮禁用',
    await page.locator('.toolbar .base-button--primary').first().isDisabled(), true, true)
  const aliceActions = await page.locator('.user-table .el-table__row').first()
    .locator('.row-action').evaluateAll((els) => els.map((e) => e.disabled))
  check('真实-只读账号删除禁用', aliceActions[2] === true, aliceActions.join(','), '第3个为true')
  await page.goto(`${BASE}/roles`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(700)
  check('真实-只读账号新增角色禁用',
    await page.locator('.toolbar .base-button--primary').first().isDisabled(), true, true)

  /* 6. 无角色 guest：路由守卫 */
  await login('admin', 'password')
  const users = await api('/users?page=1&size=100')
  const oldGuest = (users.body?.data?.list || []).find((u) => u.username === 'guest')
  if (oldGuest) await api(`/users?id=${oldGuest.id}`, { method: 'DELETE' })
  const guest = await api('/users', {
    method: 'POST',
    body: JSON.stringify({
      username: 'guest', password: 'guest123', email: 'guest@example.com', roleIds: []
    })
  })
  check('真实-创建无角色账号', guest.status === 200, guest.status, 200)

  await login('guest', 'guest123')
  check('真实-guest 落地概览', new URL(page.url()).pathname === '/overview', page.url(), '/overview')
  check('真实-guest 菜单被过滤',
    (await page.locator('.menu-item__label').count()) === 1,
    (await page.locator('.menu-item__label').allInnerTexts()).join('|'), '1 项')
  await page.goto(`${BASE}/users`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(800)
  check('真实-无权限页面被挡回', new URL(page.url()).pathname === '/overview', page.url(), '/overview')

  /* 7. 401 失效 */
  await login('admin', 'password')
  // 先回到有接口请求的页面，否则停在 /overview 不会触发 401
  await page.goto(`${BASE}/users`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.user-table .el-table__row', { timeout: 20000 })
  await page.evaluate(() => localStorage.setItem('rbac_token', 'invalid.token.value'))
  await page.reload({ waitUntil: 'networkidle' })
  await page.waitForTimeout(1500)
  check('真实-401 回到登录页', new URL(page.url()).pathname === '/login', page.url(), '/login')

  // 清理 guest：重新登录拿 token
  await login('admin', 'password')
  const again = await api('/users?page=1&size=100')
  const guest2 = (again.body?.data?.list || []).find((u) => u.username === 'guest')
  if (guest2) await api(`/users?id=${guest2.id}`, { method: 'DELETE' })
} catch (err) {
  checks.push({ name: '脚本异常', pass: false, actual: err.message, expected: '无异常' })
} finally {
  await browser.close()
}

const passed = checks.filter((c) => c.pass).length
const failed = checks.length - passed
console.log(JSON.stringify({
  total: checks.length,
  passed,
  failed,
  passRate: `${((passed / checks.length) * 100).toFixed(1)}%`,
  failures: checks.filter((c) => !c.pass)
}, null, 2))
if (failed > 0) process.exitCode = 1
