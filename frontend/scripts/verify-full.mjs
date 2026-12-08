/**
 * RBAC 前端功能与视觉全量验收
 * 覆盖：五页渲染、组件尺寸、交互（弹窗/搜索/分页/权限树/筛选）、权限禁用
 */
import { chromium } from 'playwright-core'

const BASE = 'http://127.0.0.1:5178'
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

try {
  /* ============ 1. 登录页 ============ */
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(700)
  check('登录页-标题', (await page.locator('.login-title').innerText()) === '欢迎回来', await page.locator('.login-title').innerText(), '欢迎回来')
  check('登录页-品牌名', await page.locator('.brand-name').isVisible(), true, true)
  const brandBox = await page.locator('.brand-section').boundingBox()
  check('登录页-品牌区560宽', Math.round(brandBox.width) === 560, Math.round(brandBox.width), 560)

  // 错误态
  await page.fill('input[id="username"]', 'wrong')
  await page.fill('input[id="password"]', 'wrong')
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForTimeout(900)
  const errVisible = await page.locator('.error-message.is-visible').count()
  check('登录页-错误态提示', errVisible > 0, errVisible, '>0')

  // 正确登录
  await page.fill('input[id="username"]', 'admin')
  await page.fill('input[id="password"]', 'admin123')
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForURL(/\/users/, { timeout: 15000 })
  check('登录页-跳转用户管理', /\/users/.test(page.url()), page.url(), '/users')

  /* ============ 2. 系统框架 ============ */
  await page.waitForSelector('.user-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(700)

  const headerBox = await page.locator('.app-header').boundingBox()
  check('框架-Header高64', Math.round(headerBox.height) === 64, Math.round(headerBox.height), 64)
  const sbBox = await page.locator('.app-sidebar').boundingBox()
  check('框架-Sidebar宽240', Math.round(sbBox.width) === 240, Math.round(sbBox.width), 240)
  const mainBox = await page.locator('.admin-main').boundingBox()
  check('框架-MainArea宽1200', Math.round(mainBox.width) === 1200, Math.round(mainBox.width), 1200)

  // Sidebar Active
  const activeText = await page.locator('.menu-item.is-active .menu-item__label').innerText()
  check('框架-菜单选中=用户管理', activeText === '用户管理', activeText, '用户管理')

  // User Menu 展开
  await page.locator('.user-menu__trigger').click()
  await page.waitForTimeout(400)
  const popupVisible = await page.locator('.user-menu__popup').isVisible()
  check('框架-用户菜单展开', popupVisible, popupVisible, true)
  const popupItems = await page.locator('.user-menu__item').count()
  check('框架-用户菜单2项', popupItems === 2, popupItems, 2)
  await page.locator('.app-header').click({ position: { x: 700, y: 30 } })
  await page.waitForTimeout(300)

  /* ============ 3. 用户管理 ============ */
  const avatarCount = await page.locator('.user-cell .user-avatar').count()
  check('用户-头像渲染', avatarCount > 0, avatarCount, '>0')
  const avatarBox = await page.locator('.user-cell .user-avatar').first().boundingBox()
  check('用户-头像32px', Math.round(avatarBox.width) === 32, Math.round(avatarBox.width), 32)

  const thBox = await page.locator('.user-table th.el-table__cell').first().boundingBox()
  check('用户-表头高40', Math.abs(thBox.height - 40) <= 3, Math.round(thBox.height), 40)
  const rowBox = await page.locator('.user-table .el-table__row').first().boundingBox()
  check('用户-行高56', Math.abs(rowBox.height - 56) <= 3, Math.round(rowBox.height), 56)

  // 搜索
  await page.fill('.toolbar__input input', '张')
  await page.keyboard.press('Enter')
  await page.waitForTimeout(900)
  const searchRows = await page.locator('.user-table .el-table__row').count()
  check('用户-搜索过滤生效', searchRows >= 1 && searchRows < 8, searchRows, '1~7')
  await page.fill('.toolbar__input input', '')
  await page.keyboard.press('Enter')
  await page.waitForTimeout(800)

  // 新增弹窗
  await page.getByRole('button', { name: '新增用户' }).click()
  await page.waitForTimeout(600)
  const dlg = await page.locator('.el-dialog').first().boundingBox()
  check('用户-新增弹窗480宽', Math.abs(dlg.width - 480) <= 8, Math.round(dlg.width), 480)
  const formItems = await page.locator('.el-dialog .el-form-item').count()
  check('用户-新增表单字段数', formItems >= 5, formItems, '>=5')
  await page.getByRole('button', { name: '取消' }).first().click()
  await page.waitForTimeout(500)

  // 分配角色
  await page.getByRole('button', { name: '分配角色' }).first().click()
  await page.waitForTimeout(700)
  const assignCheckboxes = await page.locator('.assign-role-list .el-checkbox').count()
  check('用户-分配角色多选', assignCheckboxes >= 4, assignCheckboxes, '>=4')
  await page.getByRole('button', { name: '取消' }).first().click()
  await page.waitForTimeout(500)

  // 删除确认
  await page.getByRole('button', { name: '删除' }).first().click()
  await page.waitForTimeout(600)
  const delLead = await page.locator('.delete-body__lead').innerText()
  check('用户-删除确认文案', delLead.includes('确定要删除'), delLead.slice(0, 20), '含确定要删除')
  await page.getByRole('button', { name: '取消' }).first().click()
  await page.waitForTimeout(500)

  /* ============ 4. 角色管理 ============ */
  await page.goto(`${BASE}/roles`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.role-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(700)

  const roleActive = await page.locator('.menu-item.is-active .menu-item__label').innerText()
  check('角色-菜单选中', roleActive === '角色管理', roleActive, '角色管理')

  const roleRows = await page.locator('.role-table .el-table__row').count()
  check('角色-列表4条', roleRows === 4, roleRows, 4)

  // 分配权限 + 权限树
  await page.getByRole('button', { name: '分配权限' }).first().click()
  await page.waitForTimeout(1200)
  const permDlg = await page.locator('.el-dialog').first().boundingBox()
  check('角色-权限弹窗560宽', Math.abs(permDlg.width - 560) <= 8, Math.round(permDlg.width), 560)

  const treeNodeCount = await page.locator('.permission-tree .el-tree-node').count()
  check('角色-权限树节点(全展开)', treeNodeCount >= 15, treeNodeCount, '>=15')

  const checkboxCount = await page.locator('.permission-tree .el-checkbox').count()
  check('角色-树节点Checkbox', checkboxCount >= 15, checkboxCount, '>=15')

  const checkedCount = await page.locator('.permission-tree .el-checkbox.is-checked').count()
  check('角色-有勾选节点', checkedCount > 0, checkedCount, '>0')
  // 超级管理员拥有全部权限，应为全选而非半选；半选场景在下方用系统管理员验证

  // 展开与折叠
  const expandedNodes = await page.locator('.permission-tree .el-tree-node.is-expanded').count()
  check('角色-树默认展开', expandedNodes > 0, expandedNodes, '>0')
  await page.getByRole('button', { name: '取消' }).first().click()
  await page.waitForTimeout(500)

  // 半选状态：系统管理员（部分权限）应出现 Indeterminate
  await page.getByRole('button', { name: '分配权限' }).nth(1).click()
  await page.waitForTimeout(1200)
  const indeterminateCount2 = await page.locator('.permission-tree .el-checkbox__input.is-indeterminate').count()
  check('角色-半选节点(系统管理员)', indeterminateCount2 > 0, indeterminateCount2, '>0')

  /* ============ 5. 审计日志 ============ */
  await page.goto(`${BASE}/audit`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.audit-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(900)

  const auditActive = await page.locator('.menu-item.is-active .menu-item__label').innerText()
  check('审计-菜单选中', auditActive === '审计日志', auditActive, '审计日志')

  const statCards = await page.locator('.stat-card').count()
  check('审计-统计卡片3个', statCards === 3, statCards, 3)

  // 时间倒序验证
  const times = await page.locator('.audit-table .el-table__row td:first-child').allInnerTexts()
  const sorted = [...times].sort((a, b) => new Date(b.replace(/\n/g, ' ')) - new Date(a.replace(/\n/g, ' ')))
  check('审计-时间倒序', JSON.stringify(times) === JSON.stringify(sorted), times.slice(0, 2).join(' | '), '倒序')

  // 筛选
  await page.locator('.filter-select').first().click()
  await page.waitForTimeout(500)
  await page.getByRole('option', { name: '安全校验' }).click()
  await page.waitForTimeout(300)
  await page.getByRole('button', { name: '查询' }).click()
  await page.waitForTimeout(900)
  const filteredRows = await page.locator('.audit-table .el-table__row').count()
  check('审计-筛选生效', filteredRows > 0 && filteredRows < 8, filteredRows, '1~7')

  // 重置
  await page.getByRole('button', { name: '重置' }).click()
  await page.waitForTimeout(900)
  const resetRows = await page.locator('.audit-table .el-table__row').count()
  check('审计-重置恢复', resetRows > 0, resetRows, '>0')

  // 详情弹窗
  await page.getByRole('button', { name: '查看详情' }).first().click()
  await page.waitForTimeout(800)
  const detailRows = await page.locator('.detail-row').count()
  check('审计-详情字段数', detailRows >= 8, detailRows, '>=8')
  await page.getByRole('button', { name: '关闭', exact: true }).click()
  await page.waitForTimeout(500)

  /* ============ 6. 权限禁用（viewer）============ */
  await page.evaluate(() => localStorage.clear())
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(600)
  await page.fill('input[id="username"]', 'viewer')
  await page.fill('input[id="password"]', 'viewer123')
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForURL(/\/users/, { timeout: 15000 })
  await page.waitForSelector('.user-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(700)

  const addDisabled = await page.locator('.toolbar .base-button').first().isDisabled()
  check('权限-viewer新增禁用', addDisabled, addDisabled, true)

  const editBtns = await page.locator('.user-table .row-action').evaluateAll((els) => els.map((e) => e.disabled))
  check('权限-viewer行操作禁用', editBtns.every(Boolean), editBtns.slice(0, 3).join(','), '全部true')

  await page.goto(`${BASE}/roles`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.role-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(700)
  const roleAddDisabled = await page.locator('.toolbar .base-button').first().isDisabled()
  check('权限-viewer新增角色禁用', roleAddDisabled, roleAddDisabled, true)

  await page.goto(`${BASE}/audit`, { waitUntil: 'networkidle' })
  await page.waitForSelector('.audit-table .el-table__row', { timeout: 20000 })
  await page.waitForTimeout(700)
  // viewer 有 audit:read，详情应可用
  const detailBtnDisabled = await page.locator('.audit-table .row-action').first().isDisabled()
  check('权限-viewer可看详情(audit:read)', detailBtnDisabled === false, detailBtnDisabled, false)

  /* ============ 7. 审计员：菜单过滤与页面级守卫 ============ */
  await page.evaluate(() => localStorage.clear())
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(600)
  await page.fill('input[id="username"]', 'auditor')
  await page.fill('input[id="password"]', 'auditor123')
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForURL(/\/audit/, { timeout: 15000 })
  await page.waitForTimeout(800)

  check('守卫-审计员落地审计页', new URL(page.url()).pathname === '/audit', page.url(), '·/audit')
  const auditorMenus = await page.locator('.menu-item__label').allInnerTexts()
  check('守卫-无权限菜单不显示',
    !auditorMenus.includes('用户管理') && !auditorMenus.includes('角色管理') && !auditorMenus.includes('权限树'),
    auditorMenus.join('|'), '仅概览+审计')
  check('守卫-审计员菜单只剩2项', auditorMenus.length === 2, auditorMenus.length, 2)

  await page.goto(`${BASE}/users`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(900)
  check('守卫-无权限页面被挡回概览',
    new URL(page.url()).pathname === '/overview', page.url(), '·/overview')

  // 权限树页需要 perm:read，审计员已无该权限，这里换管理员再验页面本身
  await page.evaluate(() => localStorage.clear())
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(500)
  await page.fill('input[id="username"]', 'admin')
  await page.fill('input[id="password"]', 'admin123')
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForURL(/\/users/, { timeout: 15000 })
  await page.goto(`${BASE}/permissions`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(1200)
  const permNodeCount = await page.locator('.perm-tree .el-tree-node').count()
  check('权限树页-渲染17个节点', permNodeCount === 17, permNodeCount, 17)
  check('权限树页-含审计分支',
    (await page.locator('.perm-tree').innerText()).includes('查看审计日志'),
    '见截图', '含查看审计日志')

  /* ============ 8. 路由守卫（未登录）============ */
  await page.evaluate(() => localStorage.clear())
  await page.goto(`${BASE}/roles`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(800)
  check('守卫-未登录跳登录页', page.url().includes('/login'), page.url(), '含/login')
  check('守卫-保留redirect', page.url().includes('redirect'), page.url(), '含redirect')
} catch (err) {
  checks.push({ name: '脚本异常', pass: false, actual: err.message, expected: '无异常' })
} finally {
  await browser.close()
}

const passed = checks.filter((c) => c.pass).length
const failed = checks.length - passed
console.log(
  JSON.stringify(
    {
      total: checks.length,
      passed,
      failed,
      passRate: `${((passed / checks.length) * 100).toFixed(1)}%`,
      failures: checks.filter((c) => !c.pass)
    },
    null,
    2
  )
)
// 有失败时返回非零退出码，便于脚本/CI 判断，而不是只看 JSON
if (failed > 0) process.exitCode = 1
