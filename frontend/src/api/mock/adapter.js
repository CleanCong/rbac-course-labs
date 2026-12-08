/**
 * Mock 适配器
 * -------------------------------------------------------------------------
 * 模拟真实后端的响应契约：{ success, data, message }
 * 加了 120~320ms 的随机延迟，用于验证 loading 状态的真实表现。
 *
 * 切换方式：.env 中 VITE_USE_MOCK=true 走本文件，false 走 request.js 真机请求。
 */
import {
  mockAccounts,
  mockUsers,
  mockRoles,
  mockAuditLogs,
  mockPermissions
} from './database'

const delay = (ms = 200) => new Promise((resolve) => setTimeout(resolve, ms))
const randomDelay = () => delay(120 + Math.floor(Math.random() * 200))

/** 深拷贝，避免外部修改污染种子数据 */
const clone = (data) => JSON.parse(JSON.stringify(data))

/**
 * 成功响应：直接返回 data（与真实 request.js 拦截器行为一致，
 * 拦截器会在 success=true 时解包返回 body.data）
 */
const ok = (data, message = 'success') => data

/**
 * 业务失败：抛出带标记的异常，由调用方（页面/store）的 catch 分支处理
 * （真实模式下由 axios 拦截器统一弹出 ElMessage.error 并 reject）
 */
const fail = (message, code = 'BUSINESS_ERROR') =>
  Promise.reject(
    Object.assign(new Error(message), { isBusinessError: true, code })
  )

/* ---------------- 可变的运行时数据（每次刷新页面重置） ---------------- */
let users = clone(mockUsers)
let roles = clone(mockRoles)
let logs = clone(mockAuditLogs)
const permissions = clone(mockPermissions)
let nextUserId = 100
let nextRoleId = 100
let nextLogId = 1000

/** 生成 JWT 形态的假 token（仅用于演示，不具备真实签名） */
function makeMockToken(username) {
  const header = btoa(JSON.stringify({ alg: 'HS256', typ: 'JWT' }))
  const payload = btoa(
    JSON.stringify({
      sub: username,
      iat: Math.floor(Date.now() / 1000),
      exp: Math.floor(Date.now() / 1000) + 8 * 3600,
      mock: true
    })
  )
  return `${header}.${payload}.mock-signature`
}

/** 分页切片 */
function paginate(list, page = 1, size = 10) {
  const p = Number(page) || 1
  const s = Number(size) || 10
  const start = (p - 1) * s
  return {
    list: list.slice(start, start + s),
    total: list.length,
    page: p,
    size: s
  }
}

/* ======================= 认证 ======================= */
export async function mockLogin({ username, password }) {
  await randomDelay()
  const account = mockAccounts.find(
    (a) => a.username === username && a.password === password
  )
  if (!account) {
    return fail('用户名或密码错误，请重新输入')
  }
  return ok({
    token: makeMockToken(account.username),
    user: clone(account.user),
    permissions: [...account.permissions]
  })
}

export async function mockLogout() {
  await delay(120)
  return ok(null, '已退出登录')
}

/* ======================= 用户 ======================= */
export async function mockGetUsers({ page = 1, size = 10, keyword = '' } = {}) {
  await randomDelay()
  const kw = (keyword || '').trim().toLowerCase()
  const filtered = kw
    ? users.filter(
        (u) =>
          u.username.toLowerCase().includes(kw) ||
          u.email.toLowerCase().includes(kw)
      )
    : users
  return ok(paginate(filtered, page, size))
}

export async function mockCreateUser(payload) {
  await randomDelay()
  const exists = users.some((u) => u.email === payload.email)
  if (exists) return fail('该邮箱已被使用')
  const roleIds = payload.roleIds || []
  const user = {
    id: nextUserId++,
    username: payload.username,
    email: payload.email,
    passwordHash: 'mock',
    status: payload.status || 'ENABLED',
    roleIds,
    roleNames: roles.filter((r) => roleIds.includes(r.id)).map((r) => r.roleName),
    createTime: new Date().toISOString().slice(0, 19).replace('T', ' ')
  }
  users.unshift(user)
  return ok(clone(user), '用户创建成功')
}

export async function mockUpdateUser(payload) {
  await randomDelay()
  const idx = users.findIndex((u) => u.id === payload.id)
  if (idx === -1) return fail('用户不存在')
  const roleIds = payload.roleIds || users[idx].roleIds
  users[idx] = {
    ...users[idx],
    ...payload,
    roleIds,
    roleNames: roles.filter((r) => roleIds.includes(r.id)).map((r) => r.roleName)
  }
  return ok(clone(users[idx]), '用户更新成功')
}

export async function mockDeleteUser(id) {
  await randomDelay()
  const idx = users.findIndex((u) => u.id === id)
  if (idx === -1) return fail('用户不存在')
  users.splice(idx, 1)
  return ok(null, '用户已删除')
}

export async function mockAssignRoles(userId, roleIds) {
  await randomDelay()
  const user = users.find((u) => u.id === userId)
  if (!user) return fail('用户不存在')
  user.roleIds = roleIds
  user.roleNames = roles.filter((r) => roleIds.includes(r.id)).map((r) => r.roleName)
  return ok(clone(user), '角色分配成功')
}

/* ======================= 角色 ======================= */
export async function mockGetRoles({ page = 1, size = 10, keyword = '' } = {}) {
  await randomDelay()
  const kw = (keyword || '').trim().toLowerCase()
  const filtered = kw
    ? roles.filter(
        (r) =>
          r.roleName.toLowerCase().includes(kw) ||
          (r.roleCode || '').toLowerCase().includes(kw)
      )
    : roles
  return ok(paginate(filtered, page, size))
}

export async function mockCreateRole(payload) {
  await randomDelay()
  if (roles.some((r) => r.roleCode === payload.roleCode)) {
    return fail('角色标识已存在')
  }
  const role = {
    id: nextRoleId++,
    roleName: payload.roleName,
    roleCode: payload.roleCode,
    description: payload.description || '',
    status: 'ENABLED',
    userCount: 0,
    permissionCount: 0,
    permissionIds: [],
    createTime: new Date().toISOString().slice(0, 19).replace('T', ' ')
  }
  roles.push(role)
  return ok(clone(role), '角色创建成功')
}

export async function mockUpdateRole(payload) {
  await randomDelay()
  const idx = roles.findIndex((r) => r.id === payload.id)
  if (idx === -1) return fail('角色不存在')
  roles[idx] = { ...roles[idx], ...payload }
  return ok(clone(roles[idx]), '角色更新成功')
}

export async function mockDeleteRole(id) {
  await randomDelay()
  const idx = roles.findIndex((r) => r.id === id)
  if (idx === -1) return fail('角色不存在')
  const role = roles[idx]
  if (role.userCount > 0) {
    return fail(`该角色当前关联 ${role.userCount} 个用户，删除前需先处理关联用户`)
  }
  roles.splice(idx, 1)
  return ok(null, '角色已删除')
}

export async function mockAssignPermissions(roleId, permissionIds) {
  await randomDelay()
  const role = roles.find((r) => r.id === roleId)
  if (!role) return fail('角色不存在')
  role.permissionIds = permissionIds
  role.permissionCount = permissionIds.length
  return ok(clone(role), '权限分配成功')
}

/* ======================= 权限 ======================= */
export async function mockGetPermissionTree() {
  await randomDelay()
  const nodes = permissions.map((p) => ({ ...p, children: [] }))
  const map = new Map(nodes.map((n) => [n.id, n]))
  const roots = []
  for (const node of nodes) {
    if (node.parentId === null || node.parentId === undefined) roots.push(node)
    else {
      const parent = map.get(node.parentId)
      if (parent) parent.children.push(node)
      else roots.push(node)
    }
  }
  return ok(roots)
}

/* ======================= 审计日志 ======================= */
export async function mockGetAuditLogs({
  page = 1,
  size = 10,
  operator = '',
  eventType = '',
  result = '',
  range = '',
  startTime = '',
  endTime = ''
} = {}) {
  await randomDelay()

  let filtered = [...logs]

  // 操作人搜索
  const kw = (operator || '').trim().toLowerCase()
  if (kw) {
    filtered = filtered.filter((l) => l.operatorName.toLowerCase().includes(kw))
  }

  // 操作类型
  if (eventType) {
    filtered = filtered.filter((l) => l.eventType === eventType)
  }

  // 操作结果
  if (result) {
    filtered = filtered.filter((l) => l.result === result)
  }

  // 时间范围
  if (range && range !== 'CUSTOM') {
    const now = new Date('2026-12-08T16:00:00')
    const hoursMap = { '24H': 24, '7D': 24 * 7, '30D': 24 * 30 }
    const hours = hoursMap[range]
    if (hours) {
      const from = new Date(now.getTime() - hours * 3600 * 1000)
      filtered = filtered.filter((l) => new Date(l.eventTime.replace(' ', 'T')) >= from)
    }
  } else if (range === 'CUSTOM' && startTime && endTime) {
    const from = new Date(startTime)
    const to = new Date(endTime)
    filtered = filtered.filter((l) => {
      const t = new Date(l.eventTime.replace(' ', 'T'))
      return t >= from && t <= to
    })
  }

  // 时间倒序（设计稿明确要求：最新操作在最上方）
  filtered.sort(
    (a, b) => new Date(b.eventTime.replace(' ', 'T')) - new Date(a.eventTime.replace(' ', 'T'))
  )

  return ok(paginate(filtered, page, size))
}

export async function mockGetAuditStatistics() {
  await randomDelay(150)
  const total = logs.length
  const success = logs.filter((l) => l.result === 'SUCCESS').length
  const failed = logs.filter((l) => l.result === 'FAILED').length
  return ok({ total, success, failed })
}

export async function mockGetAuditLogDetail(id) {
  await randomDelay(150)
  const log = logs.find((l) => l.id === Number(id))
  if (!log) return fail('日志不存在')
  return ok(clone(log))
}
