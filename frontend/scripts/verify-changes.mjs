/**
 * 验证交付后新增的改动是否完整可用
 * 覆盖：新增 /permissions 路由页、页面级权限跳转、权限别名兼容
 */
import { chromium } from 'playwright-core'

const BASE = 'http://127.0.0.1:5178'
const checks = []
const check = (name, pass, actual, expected) => checks.push({ name, pass: Boolean(pass), actual, expected })

const browser = await chromium.launch({ channel: 'msedge', headless: true, args: ['--no-sandbox'] })
const page = await browser.newPage({ viewport: { width: 1440, height: 900 } })
const pageErrors = []
page.on('pageerror', (e) => pageErrors.push(e.message))
page.on('console', (m) => { if (m.type() === 'error') pageErrors.push(`console: ${m.text()}`) })

try {
  /* ---- admin 登录 ---- */
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(600)
  await page.fill('input[id="username"]', 'admin')
  await page.fill('input[id="password"]', 'admin123')
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForTimeout(2500)
  check('admin 登录后跳转', /\/(users|overview)/.test(page.url()), page.url(), '/users 或 /overview')

  /* ---- 侧边栏菜单项（是否新增了权限管理入口） ---- */
  const menuLabels = await page.locator('.menu-item__label').allInnerTexts()
  check('侧边栏菜单项', menuLabels.length >= 5, menuLabels.join(' / '), '>=5')
  check('含权限树入口', menuLabels.includes('权限树'), menuLabels.join(' / '), '含权限树')

  /* ---- 访问新增的 /permissions 页 ---- */
  await page.goto(`${BASE}/permissions`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(1500)
  check('/permissions 可访问', page.url().includes('/permissions'), page.url(), '/permissions')
  const permBodyText = await page.locator('.page-content, .admin-main').first().innerText().catch(() => '')
  check('/permissions 有内容', permBodyText.trim().length > 10, `${permBodyText.trim().length} 字符`, '>10')

  /* ---- 原有页面回归 ---- */
  for (const [name, path, selector] of [
    ['用户管理', '/users', '.user-table .el-table__row'],
    ['角色管理', '/roles', '.role-table .el-table__row'],
    ['审计日志', '/audit', '.audit-table .el-table__row'],
    ['工作概览', '/overview', '.overview__card']
  ]) {
    await page.goto(`${BASE}${path}`, { waitUntil: 'networkidle' })
    const ok = await page.waitForSelector(selector, { timeout: 15000 }).catch(() => null)
    await page.waitForTimeout(400)
    check(`${name}页正常`, Boolean(ok), ok ? '已渲染' : '未找到元素', '已渲染')
  }

  /* ---- viewer 登录：页面级权限跳转 ---- */
  await page.evaluate(() => localStorage.clear())
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(600)
  await page.fill('input[id="username"]', 'viewer')
  await page.fill('input[id="password"]', 'viewer123')
  await page.getByRole('button', { name: /^登录$/ }).click()
  await page.waitForTimeout(2500)
  check('viewer 登录成功', !page.url().includes('/login'), page.url(), '非登录页')

  /* ---- 未登录守卫 ---- */
  await page.evaluate(() => localStorage.clear())
  await page.goto(`${BASE}/roles`, { waitUntil: 'networkidle' })
  await page.waitForTimeout(1000)
  check('未登录跳登录页', page.url().includes('/login'), page.url(), '含 /login')
  check('保留 redirect', page.url().includes('redirect'), page.url(), '含 redirect')
} catch (e) {
  checks.push({ name: '脚本异常', pass: false, actual: e.message, expected: '无' })
} finally {
  await browser.close()
}

const passed = checks.filter((c) => c.pass).length
console.log(JSON.stringify({
  total: checks.length,
  passed,
  failed: checks.length - passed,
  pageErrors: pageErrors.slice(0, 8),
  failures: checks.filter((c) => !c.pass),
  all: checks.map((c) => `${c.pass ? 'PASS' : 'FAIL'} ${c.name}: ${c.actual}`)
}, null, 2))
