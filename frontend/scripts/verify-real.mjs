/**
 * 真实接口联调验收（VITE_USE_MOCK=false）
 * -------------------------------------------------------------------------
 * 前置：
 *   1. 后端已启动：java -cp "target/classes;target/lib/*" com.rbac.web.WebServerMain sqlite 8080
 *   2. 前端已启动：VITE_USE_MOCK=false npm run dev -- --port 5178
 *
 * 覆盖：登录、用户/角色 CRUD、权限树、审计筛选与详情、无权限账号、路由守卫、401 失效。
 * 与 verify-full.mjs 的区别：这里没有 Mock，所有数据都经过 HTTP 与 SQLite。
 */
import { chromium } from 'playwright-core'

const BASE = process.env.VERIFY_BASE || 'http://127.0.0.1:5178'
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

async function apiAs(token, path, options = {}) {
  return page.evaluate(async ({ token, path, options }) => {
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
  }, { token, path, options })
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
  check('真实-权限树17节点', treeNodes === 17, treeNodes, 17)
  const checked = await page.locator('.permission-tree .el-checkbox.is-checked').count()
  check('真实-管理员权限全选', checked === 17, checked, 17)
  check('真实-权限树含审计分支',
    (await page.locator('.permission-tree').innerText()).includes('查看审计日志'),
    '见弹窗', '含查看审计日志')
  await page.getByRole('button', { name: '取消' }).first().click()
  await page.waitForTimeout(400)

  await page.goto(`${BASE}/permissions`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(900)
  check('真实-权限树页17节点',
    (await page.locator('.perm-tree .el-tree-node').count()) === 17,
    await page.locator('.perm-tree .el-tree-node').count(), 17)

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


  /* 4b. 后端越权、真实 CRUD、审计落库、权限缓存（全部走 HTTP，不经过 UI） */
  const adminToken = await page.evaluate(() => localStorage.getItem('rbac_token'))
  const tag = String(Date.now()).slice(-6)

  const rolesAll = await apiAs(adminToken, '/roles?page=1&size=20')
  const operatorRole = (rolesAll.body?.data?.list || []).find((r) => r.roleCode === 'OPERATOR')
  check('真实-角色数据带 roleCode', !!operatorRole, operatorRole?.roleCode, 'OPERATOR')

  // 隔离验证：只授 OPERATOR（含 perm:read、不含 audit:read）的账号，应能看权限树、不能看审计
  const isoName = `iso_${tag}`
  const isoCreated = await apiAs(adminToken, '/users', {
    method: 'POST',
    body: JSON.stringify({
      username: isoName, password: 'pass1234',
      email: `${isoName}@example.com`, roleIds: [operatorRole.id]
    })
  })
  const isoId = isoCreated.body?.data?.id
  check('真实-创建隔离账号', isoCreated.status === 200 && !!isoId, isoCreated.status, 200)

  const isoLogin = await apiAs(null, '/auth/login', {
    method: 'POST', body: JSON.stringify({ username: isoName, password: 'pass1234' })
  })
  const isoToken = isoLogin.body?.data?.token || ''
  const isoPerms = isoLogin.body?.data?.permissions || []
  check('真实-隔离账号含 perm:read', isoPerms.includes('perm:read'), isoPerms.join(','), '含 perm:read')
  check('真实-隔离账号不含 audit:read', !isoPerms.includes('audit:read'), isoPerms.join(','), '不含 audit:read')

  const isoTree = await apiAs(isoToken, '/permissions/tree')
  check('真实-perm:read 可读权限树', isoTree.status === 200, isoTree.status, 200)
  const isoAudit = await apiAs(isoToken, '/audit/logs?page=1&size=1')
  check('真实-无 audit:read 读审计被拒 403', isoAudit.status === 403 && isoAudit.body?.success === false,
    `${isoAudit.status}:${isoAudit.body?.message}`, '403 且 success=false')

  // alice 没有 user:add，直接打接口必须 403（与按钮置灰互相独立的两件事）
  const aliceLogin = await apiAs(null, '/auth/login', {
    method: 'POST', body: JSON.stringify({ username: 'alice', password: 'password' })
  })
  const aliceToken = aliceLogin.body?.data?.token || ''
  const aliceCreateUser = await apiAs(aliceToken, '/users', {
    method: 'POST',
    body: JSON.stringify({ username: `deny_${tag}`, password: 'pass1234', email: `deny_${tag}@example.com` })
  })
  check('真实-越权新增用户 403', aliceCreateUser.status === 403 && aliceCreateUser.body?.success === false,
    `${aliceCreateUser.status}:${aliceCreateUser.body?.message}`, '403 且 success=false')
  check('真实-403 带权限提示', /权限/.test(aliceCreateUser.body?.message || ''),
    aliceCreateUser.body?.message || '', '含“权限”')

  /* 4c. 用户完整 CRUD */
  const uName = `rt_${tag}`
  const uCreated = await apiAs(adminToken, '/users', {
    method: 'POST',
    body: JSON.stringify({ username: uName, password: 'pass1234', email: `${uName}@example.com`, roleIds: [] })
  })
  const uId = uCreated.body?.data?.id
  check('真实-新增用户(API)', uCreated.status === 200 && !!uId, uCreated.status, 200)

  const uUpdated = await apiAs(adminToken, '/users', {
    method: 'PUT',
    body: JSON.stringify({
      id: uId, username: uName, email: `${uName}.edit@example.com`,
      status: 'DISABLED', roleIds: []
    })
  })
  check('真实-修改用户并落库', uUpdated.status === 200 && uUpdated.body?.data?.status === 'DISABLED',
    `${uUpdated.status}:${uUpdated.body?.data?.status}`, 'ENABLED→DISABLED')

  const uAssigned = await apiAs(adminToken, '/users/roles', {
    method: 'PUT', body: JSON.stringify({ userId: uId, roleIds: [operatorRole.id] })
  })
  check('真实-分配用户角色', uAssigned.status === 200
    && (uAssigned.body?.data?.roleIds || []).includes(operatorRole.id),
    JSON.stringify(uAssigned.body?.data?.roleIds || []), `含 ${operatorRole.id}`)

  /* 4d. 角色完整 CRUD */
  const rName = `RT_${tag}`
  const rCreated = await apiAs(adminToken, '/roles', {
    method: 'POST',
    body: JSON.stringify({ roleName: rName, roleCode: `rt_${tag}`, description: '真实联调临时角色' })
  })
  const rId = rCreated.body?.data?.id
  check('真实-新增角色', rCreated.status === 200 && !!rId, rCreated.status, 200)

  const rUpdated = await apiAs(adminToken, '/roles', {
    method: 'PUT', body: JSON.stringify({ id: rId, description: '已修改的描述' })
  })
  check('真实-修改角色', rUpdated.status === 200 && rUpdated.body?.data?.description === '已修改的描述',
    rUpdated.body?.data?.description, '已修改的描述')

  await apiAs(adminToken, '/roles/permissions', {
    method: 'PUT', body: JSON.stringify({ roleId: rId, permissionIds: [12] })
  })
  const rReload = await apiAs(adminToken, '/roles?page=1&size=50')
  const rRow = (rReload.body?.data?.list || []).find((r) => r.id === rId)
  check('真实-分配权限持久化', !!rRow && (rRow.permissionIds || []).includes(12) && rRow.permissionCount === 1,
    JSON.stringify(rRow?.permissionIds || []), '[12]')

  // 角色还被用户引用时，删除必须被挡下
  const rGuardCreated = await apiAs(adminToken, '/roles', {
    method: 'POST',
    body: JSON.stringify({ roleName: `RG_${tag}`, roleCode: `rg_${tag}`, description: '被引用角色' })
  })
  const rGuardId = rGuardCreated.body?.data?.id
  await apiAs(adminToken, '/users/roles', {
    method: 'PUT', body: JSON.stringify({ userId: isoId, roleIds: [operatorRole.id, rGuardId] })
  })
  const guardDelete = await apiAs(adminToken, `/roles?id=${rGuardId}`, { method: 'DELETE' })
  check('真实-角色被引用时删除返回400', guardDelete.status === 400
    && /关联/.test(guardDelete.body?.message || ''),
    `${guardDelete.status}:${guardDelete.body?.message}`, '400 且提示关联用户')
  await apiAs(adminToken, '/users/roles', {
    method: 'PUT', body: JSON.stringify({ userId: isoId, roleIds: [operatorRole.id] })
  })
  const guardDelete2 = await apiAs(adminToken, `/roles?id=${rGuardId}`, { method: 'DELETE' })
  check('真实-解除引用后可删除角色', guardDelete2.status === 200, guardDelete2.status, 200)

  /* 4e. 审计落库：按事件类型 + 操作人检索，不用总数差一或首条断言 */
  const auditQuery = '/audit/logs?page=1&size=100&eventType=ROLE_CREATE&operator=admin'
  const auditBefore = await apiAs(adminToken, auditQuery)
  const beforeTotal = auditBefore.body?.data?.total ?? 0
  const rAuditName = `RA_${tag}`
  const rAuditCreated = await apiAs(adminToken, '/roles', {
    method: 'POST',
    body: JSON.stringify({ roleName: rAuditName, roleCode: `ra_${tag}`, description: '审计落库验证' })
  })
  const rAuditId = rAuditCreated.body?.data?.id
  await page.waitForTimeout(600)
  const auditAfter = await apiAs(adminToken, auditQuery)
  const afterTotal = auditAfter.body?.data?.total ?? 0
  const hit = (auditAfter.body?.data?.list || []).find((row) => String(row.details || '').includes(`roleId=${rAuditId}`))
  check('真实-审计日志记录本次操作', afterTotal > beforeTotal && !!hit,
    `${beforeTotal}→${afterTotal}`, '数量增加且能按 roleId 命中')
  check('真实-审计记录含操作人与类型', !!hit && hit.eventType === 'ROLE_CREATE' && hit.operatorName === 'admin',
    `${hit?.eventType}/${hit?.operatorName}`, 'ROLE_CREATE/admin')
  await apiAs(adminToken, `/roles?id=${rAuditId}`, { method: 'DELETE' })

  /* 4f. 权限缓存：给角色加权限后，该角色用户的下一次请求立即生效 */
  const cacheRoleName = `RC_${tag}`
  const beforeGrant = await apiAs(isoToken, '/roles', {
    method: 'POST', body: JSON.stringify({ roleName: cacheRoleName, roleCode: `rc_${tag}`, description: 'x' })
  })
  check('真实-改权限前子角色新增被拒', beforeGrant.status === 403, beforeGrant.status, 403)

  await apiAs(adminToken, '/roles/permissions', {
    method: 'PUT',
    body: JSON.stringify({ roleId: operatorRole.id, permissionIds: [3, 5, 8, 9, 12] })
  })
  const afterGrant = await apiAs(isoToken, '/roles', {
    method: 'POST', body: JSON.stringify({ roleName: `${cacheRoleName}B`, roleCode: `rc${tag}b`, description: 'x' })
  })
  check('真实-授权后同一 token 立即生效(缓存已失效)', afterGrant.status === 200, afterGrant.status, 200)
  const cacheCreatedId = afterGrant.body?.data?.id

  await apiAs(adminToken, '/roles/permissions', {
    method: 'PUT', body: JSON.stringify({ roleId: operatorRole.id, permissionIds: [3, 5, 8, 12] })
  })
  const afterRevoke = await apiAs(isoToken, '/roles', {
    method: 'POST', body: JSON.stringify({ roleName: `${cacheRoleName}C`, roleCode: `rc${tag}c`, description: 'x' })
  })
  check('真实-收回权限后同一 token 立即被拒', afterRevoke.status === 403, afterRevoke.status, 403)
  if (cacheCreatedId) await apiAs(adminToken, `/roles?id=${cacheCreatedId}`, { method: 'DELETE' })

  /* 4g. 清理 4c~4d 造出来的数据 */
  await apiAs(adminToken, `/users?id=${uId}`, { method: 'DELETE' })
  await apiAs(adminToken, `/roles?id=${rId}`, { method: 'DELETE' })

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

  // 零权限账号直接打接口：必须由后端拦，而不是靠前端路由守卫
  const guestLogin = await apiAs(null, '/auth/login', {
    method: 'POST', body: JSON.stringify({ username: 'guest', password: 'guest123' })
  })
  const guestToken = guestLogin.body?.data?.token || ''
  const guestUsers = await apiAs(guestToken, '/users?page=1&size=1')
  check('真实-零权限直连用户列表 403', guestUsers.status === 403 && guestUsers.body?.success === false,
    `${guestUsers.status}:${guestUsers.body?.message}`, '403 且 success=false')
  const guestAudit = await apiAs(guestToken, '/audit/logs?page=1&size=1')
  check('真实-零权限直连审计 403', guestAudit.status === 403, guestAudit.status, 403)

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

  /* 7b. Token 三种异常：缺失、畸形、签名被改 */
  const adminToken2 = await page.evaluate(() => localStorage.getItem('rbac_token'))
  const noToken = await apiAs(null, '/users?page=1&size=1')
  check('真实-缺 token 401', noToken.status === 401, noToken.status, 401)
  const malformed = await apiAs('not-a-jwt', '/users?page=1&size=1')
  check('真实-畸形 token 401', malformed.status === 401, malformed.status, 401)
  const parts = String(adminToken2 || '').split('.')
  const tamperedToken = parts.length === 3 ? `${parts[0]}.${parts[1]}.AAAA${parts[2].slice(4)}` : 'x.y.z'
  const tamperedRes = await apiAs(tamperedToken, '/users?page=1&size=1')
  check('真实-篡改签名 401', tamperedRes.status === 401, tamperedRes.status, 401)

  // 清理 guest：重新登录拿 token
  await login('admin', 'password')
  const again = await api('/users?page=1&size=100')
  const guest2 = (again.body?.data?.list || []).find((u) => u.username === 'guest')
  if (guest2) await api(`/users?id=${guest2.id}`, { method: 'DELETE' })
  const iso2 = (again.body?.data?.list || []).find((u) => u.username.startsWith('iso_'))
  if (iso2) await api(`/users?id=${iso2.id}`, { method: 'DELETE' })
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
