/**
 * RBAC 前端程序化视觉验收脚本
 * 用本机 Edge 实测渲染结果，与 Figma 设计稿规格逐项比对。
 * 输出结构化 JSON 报告。
 */
import { chromium } from 'playwright-core'

const BASE = 'http://127.0.0.1:5178'
const results = []
const fail = []

function check(name, actual, expected, opts = {}) {
  const tol = opts.tol ?? 2
  const pass =
    typeof actual === 'number'
      ? Math.abs(actual - expected) <= tol
      : actual === expected
  results.push({ name, actual, expected, pass })
  if (!pass) fail.push({ name, actual, expected })
}

const browser = await chromium.launch({
  channel: 'msedge',
  headless: true,
  args: ['--no-sandbox', '--disable-dev-shm-usage']
})
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })

try {
  /* ============ 登录页 ============ */
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(800)

  const loginBrand = await page.locator('.brand-section').boundingBox()
  check('登录-品牌区宽', Math.round(loginBrand.width), 560, { tol: 4 })
  check('登录-品牌区高', Math.round(loginBrand.height), 900, { tol: 4 })

  const loginForm = await page.locator('.login-inner').boundingBox()
  check('登录-表单区最大宽', Math.round(loginForm.width), 400, { tol: 6 })

  const loginTitle = await page.locator('.login-title').boundingBox()
  check('登录-标题字号', await page.locator('.login-title').evaluate(el => parseFloat(getComputedStyle(el).fontSize)), 30, { tol: 1 })

  const brandLogo = await page.locator('.brand-logo').boundingBox()
  check('登录-品牌Logo尺寸', Math.round(brandLogo.width), 56, { tol: 2 })

  // 登录并跳转
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForURL(/\/users/, { timeout: 15000 })
  await page.waitForTimeout(1200)

  /* ============ 系统框架 ============ */
  const headerBox = await page.locator('.app-header').boundingBox()
  check('框架-Header高', Math.round(headerBox.height), 64, { tol: 2 })

  const sidebarBox = await page.locator('.app-sidebar').boundingBox()
  check('框架-Sidebar宽', Math.round(sidebarBox.width), 240, { tol: 2 })
  check('框架-Sidebar高', Math.round(sidebarBox.height), 836, { tol: 4 })

  const mainBox = await page.locator('.admin-main').boundingBox()
  check('框架-MainArea宽', Math.round(mainBox.width), 1200, { tol: 4 })

  // 侧边栏菜单项
  const menuItemBox = await page.locator('.menu-item').first().boundingBox()
  check('框架-菜单项高', Math.round(menuItemBox.height), 40, { tol: 2 })

  // 用户菜单触发器
  const userMenuTrigger = await page.locator('.user-menu__trigger').boundingBox()
  check('框架-用户菜单触发高', Math.round(userMenuTrigger.height), 36, { tol: 2 })

  /* ============ 用户管理 ============ */
  const pageTitle = await page.locator('.page-title').boundingBox()
  check('用户-页面标题字号', await page.locator('.page-title').evaluate(el => parseFloat(getComputedStyle(el).fontSize)), 24, { tol: 1 })

  const toolbarBox = await page.locator('.toolbar').boundingBox()
  check('用户-工具栏高', Math.round(toolbarBox.height), 56, { tol: 2 })

  // 等表格真实渲染出数据行，避免 v-loading 期间测量
  await page.waitForSelector('.user-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(600)

  // 表格表头高
  const thBox = await page.locator('.user-table th.el-table__cell').first().boundingBox()
  check('用户-表头高', Math.round(thBox.height), 40, { tol: 3 })

  // 表格行高
  const rowBox = await page.locator('.user-table .el-table__row').first().boundingBox()
  check('用户-行高', Math.round(rowBox.height), 56, { tol: 3 })

  // 头像
  const avatarBox = await page.locator('.user-cell .user-avatar').first().boundingBox()
  check('用户-头像尺寸', Math.round(avatarBox.width), 32, { tol: 2 })

  // 分页
  const pagerBox = await page.locator('.pagination-bar .el-pagination').boundingBox()
  check('用户-分页存在', pagerBox ? 1 : 0, 1)

  // 新增弹窗
  await page.getByRole('button', { name: '新增用户' }).click()
  await page.waitForTimeout(600)
  const dialogBox = await page.locator('.el-dialog').first().boundingBox()
  check('用户-弹窗宽', Math.round(dialogBox.width), 480, { tol: 6 })
  await page.keyboard.press('Escape')
  await page.waitForTimeout(400)

  /* ============ 角色管理 ============ */
  await page.goto(`${BASE}/roles`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.role-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(600)

  const roleRowBox = await page.locator('.role-table .el-table__row').first().boundingBox()
  check('角色-行高', Math.round(roleRowBox.height), 56, { tol: 3 })

  // 分配权限弹窗 + 权限树
  await page.getByRole('button', { name: '分配权限' }).first().click()
  await page.waitForTimeout(1200)
  const permDialog = await page.locator('.el-dialog').first().boundingBox()
  check('角色-分配权限弹窗宽', Math.round(permDialog.width), 560, { tol: 6 })
  const treeNodes = await page.locator('.el-tree .el-tree-node').count()
  check('角色-权限树节点数', treeNodes >= 3, true)
  // 勾选一个叶子
  await page.locator('.el-tree .el-tree-node__content').nth(2).click()
  await page.waitForTimeout(300)
  await page.keyboard.press('Escape')
  await page.waitForTimeout(400)

  /* ============ 审计日志 ============ */
  await page.goto(`${BASE}/audit`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.audit-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(800)

  const filterBox = await page.locator('.filter-toolbar').boundingBox()
  check('审计-筛选栏存在', filterBox ? 1 : 0, 1)

  const statCards = await page.locator('.stat-card').count()
  check('审计-统计卡片数', statCards, 3)

  const auditRowBox = await page.locator('.audit-table .el-table__row').first().boundingBox()
  check('审计-行高', Math.round(auditRowBox.height), 56, { tol: 3 })

  // 详情弹窗
  await page.getByRole('button', { name: '查看详情' }).first().click()
  await page.waitForTimeout(600)
  const detailDialog = await page.locator('.el-dialog').first().boundingBox()
  check('审计-详情弹窗宽', Math.round(detailDialog.width), 480, { tol: 6 })
  await page.keyboard.press('Escape')
  await page.waitForTimeout(400)

  /* ============ 无权限演示（viewer）============ */
  await page.evaluate(() => localStorage.clear())
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(600)
  await page.fill('input[id="username"]', 'viewer')
  await page.fill('input[id="password"]', 'viewer123')
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForURL(/\/users/, { timeout: 15000 })
  await page.waitForTimeout(1000)

  const disabledAddBtn = await page.locator('.toolbar .base-button--primary').first().evaluate(el => el.disabled)
  check('权限-viewer新增按钮禁用', disabledAddBtn, true)

  const disabledRowAction = await page.locator('.user-table .row-action').first().evaluate(el => el.disabled)
  check('权限-viewer编辑按钮禁用', disabledRowAction, true)

  await page.goto(`${BASE}/audit`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(1000)
  // viewer 具备 perm:read（审计查看暂用该码），详情应可用而不是禁用
  const disabledDetail = await page.locator('.audit-table .row-action').first().evaluate(el => el.disabled)
  check('权限-viewer可看详情(perm:read)', disabledDetail, false)
} catch (err) {
  fail.push({ name: '脚本异常', actual: err.message, expected: '无异常' })
} finally {
  await browser.close()
}

console.log(JSON.stringify({
  total: results.length,
  passed: results.filter(r => r.pass).length,
  failed: fail.length,
  details: results,
  failures: fail
}, null, 2))

// 有失败时返回非零退出码，便于脚本/CI 判断
if (fail.length > 0) process.exitCode = 1
