/**
 * Mock 数据层
 * -------------------------------------------------------------------------
 * 说明：
 *   - 后端已有 REST 层（课程仓库 com.rbac.web），真实模式见 VITE_USE_MOCK=false。
 *   - 本 Mock 层只用于脱离后端演示与前端自动化回归；数据形状与真实接口一致，
 *     权限树节点、权限码、状态枚举都对齐后端 permissions 表与 PermissionCodes。
 *   - Mock 数据结构严格对齐后端 model：
 *       User       : id, username, passwordHash, email, status, createTime
 *       Role       : id, roleName, description, status, createTime
 *       Permission : id, parentId, permCode, permName, resource, action, createTime
 *       AuditLog   : id, eventType, eventTime, operatorId, operatorName, details
 *   - 所有字段已转 camelCase；状态枚举沿用后端 UserStatus / RoleStatus。
 *
 * 【重要】这里是模拟数据；真实联调由 scripts/verify-real.mjs 覆盖。
 */

/* ---------------- 用户状态枚举（对齐 UserStatus） ---------------- */
export const USER_STATUS = {
  ENABLED: 'ENABLED',
  DISABLED: 'DISABLED'
}

/* ---------------- 角色状态枚举（对齐 RoleStatus） ---------------- */
export const ROLE_STATUS = {
  ENABLED: 'ENABLED',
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
  { id: 15, parentId: 13, permCode: 'perm:assign', permName: '分配用户角色', resource: 'perm', action: 'assign', overrideParent: false, createTime: '2026-11-02 10:00:00' },

  // ---- 审计管理（system:audit）----
  { id: 16, parentId: 1, permCode: 'audit', permName: '审计管理', resource: 'audit', action: 'manage', overrideParent: false, createTime: '2026-11-02 10:00:00' },
  { id: 17, parentId: 16, permCode: 'audit:read', permName: '查看审计日志', resource: 'audit', action: 'read', overrideParent: false, createTime: '2026-11-02 10:00:00' }
]

/* ---------------- 角色种子 ---------------- */
export const mockRoles = [
  {
    id: 1,
    roleName: '超级管理员',
    roleCode: 'super_admin',
    description: '系统最高权限，可管理全部模块',
    status: ROLE_STATUS.ENABLED,
    userCount: 12,
    permissionCount: 17,
    permissionIds: [1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17],
    createTime: '2026-11-02 10:00:00'
  },
  {
    id: 2,
    roleName: '系统管理员',
    roleCode: 'admin',
    description: '管理用户与角色配置',
    status: ROLE_STATUS.ENABLED,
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
    status: ROLE_STATUS.ENABLED,
    userCount: 156,
    permissionCount: 2,
    permissionIds: [1, 3],
    createTime: '2026-11-10 14:05:00'
  },
  {
    id: 4,
    roleName: '审计员',
    roleCode: 'auditor',
    description: '查看审计日志与权限树',
    status: ROLE_STATUS.ENABLED,
    userCount: 4,
    permissionCount: 3,
    permissionIds: [1, 14, 17],
    createTime: '2026-11-18 11:30:00'
  }
]

/* ---------------- 用户种子 ---------------- */
export const mockUsers = [
  { id: 1, username: '张明', email: 'zhangming@example.com', passwordHash: 'mock', status: USER_STATUS.ENABLED, roleIds: [1], roleNames: ['超级管理员'], createTime: '2026-11-02 10:12:00' },
  { id: 2, username: '李华', email: 'lihua@example.com', passwordHash: 'mock', status: USER_STATUS.ENABLED, roleIds: [2], roleNames: ['系统管理员'], createTime: '2026-11-03 09:30:00' },
  { id: 3, username: '王芳', email: 'wangfang@example.com', passwordHash: 'mock', status: USER_STATUS.DISABLED, roleIds: [4], roleNames: ['审计员'], createTime: '2026-11-05 15:45:00' },
  { id: 4, username: '陈伟', email: 'chenwei@example.com', passwordHash: 'mock', status: USER_STATUS.ENABLED, roleIds: [3], roleNames: ['普通用户'], createTime: '2026-11-08 11:20:00' },
  { id: 5, username: '刘洋', email: 'liuyang@example.com', passwordHash: 'mock', status: USER_STATUS.ENABLED, roleIds: [1], roleNames: ['超级管理员'], createTime: '2026-11-12 16:08:00' },
  { id: 6, username: '赵敏', email: 'zhaomin@example.com', passwordHash: 'mock', status: USER_STATUS.ENABLED, roleIds: [3], roleNames: ['普通用户'], createTime: '2026-11-15 10:02:00' },
  { id: 7, username: '孙悦', email: 'sunyue@example.com', passwordHash: 'mock', status: USER_STATUS.ENABLED, roleIds: [2], roleNames: ['系统管理员'], createTime: '2026-11-20 13:44:00' },
  { id: 8, username: '周杰', email: 'zhoujie@example.com', passwordHash: 'mock', status: USER_STATUS.DISABLED, roleIds: [3], roleNames: ['普通用户'], createTime: '2026-11-23 08:55:00' }
]

/* ---------------- 审计日志种子（时间倒序） ---------------- */
export const mockAuditLogs = [
  {
    id: 1,
    eventType: 'SECURITY_AUDIT',
    eventTime: '2026-12-08 14:32:05',
    operatorId: 1,
    operatorName: '张明',
    details: 'endpoint=RoleService.assignPermissionsToRole;requiredPermission=role:assign;result=ALLOWED;detail=校验通过',
    result: 'SUCCESS'
  },
  {
    id: 2,
    eventType: 'ROLE_ASSIGN',
    eventTime: '2026-12-08 13:47:18',
    operatorId: 2,
    operatorName: '李华',
    details: 'roleId=2;roleName=系统管理员;grantedIds=3,5;grantedCodes=user:read,user:update',
    result: 'SUCCESS'
  },
  {
    id: 3,
    eventType: 'LOGIN_SUCCESS',
    eventTime: '2026-12-08 12:15:33',
    operatorId: 3,
    operatorName: '王芳',
    details: 'username=wangfang',
    result: 'SUCCESS'
  },
  {
    id: 4,
    eventType: 'SECURITY_AUDIT',
    eventTime: '2026-12-08 11:02:41',
    operatorId: 4,
    operatorName: '陈伟',
    details: 'endpoint=UserService.deleteUser;requiredPermission=user:delete;result=DENIED;detail=缺少权限：user:delete',
    result: 'FAILED'
  },
  {
    id: 5,
    eventType: 'ROLE_CREATE',
    eventTime: '2026-12-08 09:38:12',
    operatorId: 5,
    operatorName: '刘洋',
    details: 'roleId=9;roleName=审计观察员',
    result: 'SUCCESS'
  },
  {
    id: 6,
    eventType: 'LOGIN_FAILURE',
    eventTime: '2026-12-07 18:24:50',
    operatorId: null,
    operatorName: '周杰',
    details: 'reason=密码错误;username=周杰',
    result: 'FAILED'
  },
  {
    id: 7,
    eventType: 'SECURITY_AUDIT',
    eventTime: '2026-12-07 16:12:07',
    operatorId: null,
    operatorName: 'anonymous',
    details: 'endpoint=UserService.findUsersByCondition;requiredPermission=user:read;result=UNAUTHENTICATED;detail=未登录或身份缺失',
    result: 'FAILED'
  },
  {
    id: 8,
    eventType: 'PERMISSION_ASSIGN',
    eventTime: '2026-12-07 10:48:29',
    operatorId: 2,
    operatorName: '李华',
    details: 'roleId=3;roleName=审计员;grantedCodes=perm:read',
    result: 'SUCCESS'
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
      status: USER_STATUS.ENABLED,
      roles: [{ id: 1, roleName: '超级管理员', roleCode: 'super_admin' }]
    },
    // 权限码由「后端」返回，前端只消费，不做推导；与实验五 PermissionCodes 逐字一致
    permissions: [
      'user:read', 'user:add', 'user:update', 'user:delete', 'perm:assign',
      'role:read', 'role:add', 'role:update', 'role:delete', 'role:assign',
      'perm:read', 'audit:read'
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
      status: USER_STATUS.ENABLED,
      roles: [{ id: 3, roleName: '普通用户', roleCode: 'user' }]
    },
    permissions: ['user:read', 'role:read', 'perm:read', 'audit:read']
  },
  {
    // 只有审计查看权限：用于验证路由守卫与菜单过滤（audit:read 独立于 perm:read）
    username: 'auditor',
    password: 'auditor123',
    user: {
      id: 102,
      username: '审计员',
      email: 'auditor@example.com',
      status: USER_STATUS.ENABLED,
      roles: [{ id: 4, roleName: '审计员', roleCode: 'auditor' }]
    },
    permissions: ['audit:read']
  }
]