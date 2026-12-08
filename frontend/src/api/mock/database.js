/**
 * Mock 数据层
 * -------------------------------------------------------------------------
 * 说明：
 *   - 本项目后端（实验一~五）是纯 Java 服务层，尚未提供 REST 接口。
 *   - 因此前端按照「实验六任务书的接口契约」定义 API，并提供本 Mock 层，
 *     使五个页面可以独立运行与演示。
 *   - Mock 数据结构严格对齐后端 model：
 *       User       : id, username, passwordHash, email, status, createTime
 *       Role       : id, roleName, description, status, createTime
 *       Permission : id, parentId, permCode, permName, resource, action, createTime
 *       AuditLog   : id, eventType, eventTime, operatorId, operatorName, details
 *   - 所有字段已转 camelCase；状态枚举沿用后端 UserStatus / RoleStatus。
 *
 * 【重要】这些是模拟数据，不代表已与真实后端联通。
 */

/* ---------------- 用户状态枚举（对齐 UserStatus） ---------------- */
export const USER_STATUS = {
  ACTIVE: 'ACTIVE',
  DISABLED: 'DISABLED'
}

/* ---------------- 角色状态枚举（对齐 RoleStatus） ---------------- */
export const ROLE_STATUS = {
  ACTIVE: 'ACTIVE',
  DISABLED: 'DISABLED'
}

/* ---------------- 权限种子：三层树（system → user → user:add） ---------------- */
export const mockPermissions = [
  // ---- 系统管理（system）----
  { id: 1, parentId: null, permCode: 'system', permName: '系统管理', resource: 'system', action: 'manage', overrideParent: false, createTime: '2026-11-02 10:00:00' },

  // ---- 用户管理（system:user）----
  { id: 2, parentId: 1, permCode: 'user', permName: '用户管理', resource: 'user', action: 'manage', overrideParent: false, createTime: '2026-11-02 10:00:00' },
  { id: 3, parentId: 2, permCode: 'user:read', permName: '查看用户', resource: 'user', action: 'read', overrideParent: false, createTime: '2026-11-02 10:00:00' },
  { id: 4, parentId: 2, permCode: 'user:add', permName: '新增用户', resource: 'user', action: 'add', overrideParent: false, createTime: '2026-11-02 10:00:00' },
  { id: 5, parentId: 2, permCode: 'user:update', permName: '修改用户', resource: 'user', action: 'update', overrideParent: false, createTime: '2026-11-02 10:00:00' },
  { id: 6, parentId: 2, permCode: 'user:delete', permName: '删除用户', resource: 'user', action: 'delete', overrideParent: false, createTime: '2026-11-02 10:00:00' },

  // ---- 角色管理（system:role）----
  { id: 7, parentId: 1, permCode: 'role', permName: '角色管理', resource: 'role', action: 'manage', overrideParent: false, createTime: '2026-11-02 10:00:00' },
  { id: 8, parentId: 7, permCode: 'role:read', permName: '查看角色', resource: 'role', action: 'read', overrideParent: false, createTime: '2026-11-02 10:00:00' },
  { id: 9, parentId: 7, permCode: 'role:add', permName: '新增角色', resource: 'role', action: 'add', overrideParent: false, createTime: '2026-11-02 10:00:00' },
  { id: 10, parentId: 7, permCode: 'role:update', permName: '修改角色', resource: 'role', action: 'update', overrideParent: false, createTime: '2026-11-02 10:00:00' },
  { id: 11, parentId: 7, permCode: 'role:delete', permName: '删除角色', resource: 'role', action: 'delete', overrideParent: false, createTime: '2026-11-02 10:00:00' },
  { id: 12, parentId: 7, permCode: 'role:assign', permName: '分配角色权限', resource: 'role', action: 'assign', overrideParent: false, createTime: '2026-11-02 10:00:00' },

  // ---- 权限管理（system:perm）----
  { id: 13, parentId: 1, permCode: 'perm', permName: '权限管理', resource: 'perm', action: 'manage', overrideParent: false, createTime: '2026-11-02 10:00:00' },
  { id: 14, parentId: 13, permCode: 'perm:read', permName: '查看权限', resource: 'perm', action: 'read', overrideParent: false, createTime: '2026-11-02 10:00:00' },
  { id: 15, parentId: 13, permCode: 'perm:assign', permName: '分配用户角色', resource: 'perm', action: 'assign', overrideParent: false, createTime: '2026-11-02 10:00:00' }
]

/* ---------------- 角色种子 ---------------- */
export const mockRoles = [
  {
    id: 1,
    roleName: '超级管理员',
    roleCode: 'super_admin',
    description: '系统最高权限，可管理全部模块',
    status: ROLE_STATUS.ACTIVE,
    userCount: 12,
    permissionCount: 15,
    permissionIds: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15],
    createTime: '2026-11-02 10:00:00'
  },
  {
    id: 2,
    roleName: '系统管理员',
    roleCode: 'admin',
    description: '管理用户与角色配置',
    status: ROLE_STATUS.ACTIVE,
    userCount: 8,
    permissionCount: 10,
    permissionIds: [1, 2, 3, 4, 5, 7, 8, 9, 10, 12],
    createTime: '2026-11-05 09:20:00'
  },
  {
    id: 3,
    roleName: '普通用户',
    roleCode: 'user',
    description: '基础访问权限',
    status: ROLE_STATUS.ACTIVE,
    userCount: 156,
    permissionCount: 2,
    permissionIds: [1, 3],
    createTime: '2026-11-10 14:05:00'
  },
  {
    id: 4,
    roleName: '审计员',
    roleCode: 'auditor',
    description: '查看权限与审计日志',
    status: ROLE_STATUS.ACTIVE,
    userCount: 4,
    permissionCount: 3,
    permissionIds: [1, 13, 14],
    createTime: '2026-11-18 11:30:00'
  }
]

/* ---------------- 用户种子 ---------------- */
export const mockUsers = [
  { id: 1, username: '张明', email: 'zhangming@example.com', passwordHash: 'mock', status: USER_STATUS.ACTIVE, roleIds: [1], roleNames: ['超级管理员'], createTime: '2026-11-02 10:12:00' },
  { id: 2, username: '李华', email: 'lihua@example.com', passwordHash: 'mock', status: USER_STATUS.ACTIVE, roleIds: [2], roleNames: ['系统管理员'], createTime: '2026-11-03 09:30:00' },
  { id: 3, username: '王芳', email: 'wangfang@example.com', passwordHash: 'mock', status: USER_STATUS.DISABLED, roleIds: [4], roleNames: ['审计员'], createTime: '2026-11-05 15:45:00' },
  { id: 4, username: '陈伟', email: 'chenwei@example.com', passwordHash: 'mock', status: USER_STATUS.ACTIVE, roleIds: [3], roleNames: ['普通用户'], createTime: '2026-11-08 11:20:00' },
  { id: 5, username: '刘洋', email: 'liuyang@example.com', passwordHash: 'mock', status: USER_STATUS.ACTIVE, roleIds: [1], roleNames: ['超级管理员'], createTime: '2026-11-12 16:08:00' },
  { id: 6, username: '赵敏', email: 'zhaomin@example.com', passwordHash: 'mock', status: USER_STATUS.ACTIVE, roleIds: [3], roleNames: ['普通用户'], createTime: '2026-11-15 10:02:00' },
  { id: 7, username: '孙悦', email: 'sunyue@example.com', passwordHash: 'mock', status: USER_STATUS.ACTIVE, roleIds: [2], roleNames: ['系统管理员'], createTime: '2026-11-20 13:44:00' },
  { id: 8, username: '周杰', email: 'zhoujie@example.com', passwordHash: 'mock', status: USER_STATUS.DISABLED, roleIds: [3], roleNames: ['普通用户'], createTime: '2026-11-23 08:55:00' }
]

/* ---------------- 审计日志种子（时间倒序） ---------------- */
export const mockAuditLogs = [
  {
    id: 1,
    logCode: 'ALT-20261208-0142',
    eventType: 'USER_MANAGEMENT',
    eventTime: '2026-12-08 14:32:05',
    operatorId: 1,
    operatorName: '张明',
    operatorEmail: 'zhangming@example.com',
    action: '更新用户角色分配',
    targetType: 'USER',
    targetName: '张明',
    ipAddress: '192.168.1.23',
    result: 'SUCCESS',
    description: '更新用户「张明」的角色分配，将角色由普通用户变更为管理员',
    detail: 'POST /api/users/42/roles · 管理控制台 Web 端 · 耗时 128ms · 会话 sess_8f2a',
    failReason: null
  },
  {
    id: 2,
    logCode: 'ALT-20261208-0139',
    eventType: 'ROLE_MANAGEMENT',
    eventTime: '2026-12-08 13:47:18',
    operatorId: 2,
    operatorName: '李华',
    operatorEmail: 'lihua@example.com',
    action: '修改角色权限配置',
    targetType: 'ROLE',
    targetName: '系统管理员',
    ipAddress: '10.0.2.55',
    result: 'SUCCESS',
    description: '为角色「系统管理员」新增 role:update 权限',
    detail: 'PUT /api/roles/2/permissions · 管理控制台 Web 端 · 耗时 214ms · 会话 sess_2b91',
    failReason: null
  },
  {
    id: 3,
    logCode: 'ALT-20261208-0131',
    eventTime: '2026-12-08 12:15:33',
    eventType: 'AUTH',
    operatorId: 3,
    operatorName: '王芳',
    operatorEmail: 'wangfang@example.com',
    action: '用户登录',
    targetType: 'USER',
    targetName: '王芳',
    ipAddress: '172.16.0.8',
    result: 'SUCCESS',
    description: '用户「王芳」通过管理控制台登录',
    detail: 'POST /api/auth/login · 管理控制台 Web 端 · 耗时 86ms · 会话 sess_7c4d',
    failReason: null
  },
  {
    id: 4,
    logCode: 'ALT-20261208-0098',
    eventTime: '2026-12-08 11:02:41',
    eventType: 'PERMISSION',
    operatorId: 4,
    operatorName: '陈伟',
    operatorEmail: 'chenwei@example.com',
    action: '尝试删除用户权限',
    targetType: 'USER',
    targetName: '刘洋',
    ipAddress: '192.168.1.99',
    result: 'FAILED',
    description: '尝试删除用户「刘洋」的访问权限',
    detail: 'POST /api/users/51/permissions · 管理控制台 Web 端 · 耗时 96ms · 会话 sess_3c7b',
    failReason: '权限不足：当前账号缺少 user:delete 权限，操作被拒绝（403）'
  },
  {
    id: 5,
    logCode: 'ALT-20261208-0087',
    eventTime: '2026-12-08 09:38:12',
    eventType: 'USER_MANAGEMENT',
    operatorId: 5,
    operatorName: '刘洋',
    operatorEmail: 'liuyang@example.com',
    action: '新增用户账号',
    targetType: 'USER',
    targetName: '赵敏',
    ipAddress: '10.0.3.12',
    result: 'SUCCESS',
    description: '新增用户「赵敏」，初始角色为普通用户',
    detail: 'POST /api/users · 管理控制台 Web 端 · 耗时 156ms · 会话 sess_9a1f',
    failReason: null
  },
  {
    id: 6,
    logCode: 'ALT-20261207-0233',
    eventTime: '2026-12-07 18:24:50',
    eventType: 'ROLE_MANAGEMENT',
    operatorId: 1,
    operatorName: '张明',
    operatorEmail: 'zhangming@example.com',
    action: '创建新角色',
    targetType: 'ROLE',
    targetName: '审计观察员',
    ipAddress: '192.168.1.23',
    result: 'SUCCESS',
    description: '创建角色「审计观察员」（audit_viewer），拥有 perm:read 权限（审计查看暂用该码）',
    detail: 'POST /api/roles · 管理控制台 Web 端 · 耗时 103ms · 会话 sess_8f2a',
    failReason: null
  },
  {
    id: 7,
    logCode: 'ALT-20261207-0221',
    eventTime: '2026-12-07 16:12:07',
    eventType: 'AUTH',
    operatorId: 8,
    operatorName: '周杰',
    operatorEmail: 'zhoujie@example.com',
    action: '用户登录',
    targetType: 'USER',
    targetName: '周杰',
    ipAddress: '172.16.0.31',
    result: 'FAILED',
    description: '用户「周杰」尝试登录管理控制台',
    detail: 'POST /api/auth/login · 管理控制台 Web 端 · 耗时 64ms · 会话 sess_0e57',
    failReason: '账号已被禁用（DISABLED），禁止登录'
  },
  {
    id: 8,
    logCode: 'ALT-20261207-0198',
    eventTime: '2026-12-07 10:48:29',
    eventType: 'PERMISSION',
    operatorId: 2,
    operatorName: '李华',
    operatorEmail: 'lihua@example.com',
    action: '分配角色权限',
    targetType: 'ROLE',
    targetName: '审计员',
    ipAddress: '10.0.2.55',
    result: 'SUCCESS',
    description: '为角色「审计员」授予 perm:read 权限',
    detail: 'PUT /api/roles/4/permissions · 管理控制台 Web 端 · 耗时 187ms · 会话 sess_2b91',
    failReason: null
  }
]

/* ---------------- 登录账号（Mock） ---------------- */
export const mockAccounts = [
  {
    username: 'admin',
    password: 'admin123',
    user: {
      id: 100,
      username: '管理员',
      email: 'admin@example.com',
      status: USER_STATUS.ACTIVE,
      roles: [{ id: 1, roleName: '超级管理员', roleCode: 'super_admin' }]
    },
    // 权限码由「后端」返回，前端只消费，不做推导；与实验五 PermissionCodes 逐字一致
    permissions: [
      'user:read', 'user:add', 'user:update', 'user:delete', 'perm:assign',
      'role:read', 'role:add', 'role:update', 'role:delete', 'role:assign',
      'perm:read'
    ]
  },
  {
    // 只读账号：用于演示「无权限时按钮置灰」
    username: 'viewer',
    password: 'viewer123',
    user: {
      id: 101,
      username: '只读访客',
      email: 'viewer@example.com',
      status: USER_STATUS.ACTIVE,
      roles: [{ id: 3, roleName: '普通用户', roleCode: 'user' }]
    },
    permissions: ['user:read', 'role:read', 'perm:read']
  },
  {
    // 只有审计/权限查看权限：用于验证路由守卫会把无权限页面挡回去
    username: 'auditor',
    password: 'auditor123',
    user: {
      id: 102,
      username: '审计员',
      email: 'auditor@example.com',
      status: USER_STATUS.ACTIVE,
      roles: [{ id: 4, roleName: '审计员', roleCode: 'auditor' }]
    },
    permissions: ['perm:read']
  }
]