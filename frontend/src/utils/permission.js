/**
 * 权限码工具
 * -------------------------------------------------------------------------
 * 设计原则（实验五/六要求）：
 *   前端只负责「根据后端返回的权限码」决定 UI 的显示 / 禁用，
 *   不做任何授权决策，也不通过角色名去推导权限。
 *   真正的安全校验在实验五的后端代理层（@RequiresPermission）。
 *
 * 两套词表并存，是这套代码里唯一需要解释的“多余”设计：
 *   - 实验六任务书（第 2 页接口表、3.4 路由示例）用的是页面级词表：
 *     user:view / role:view / permission:view / audit:view；
 *   - 实验五后端的 permissions 表用的是 resource:action 形态：
 *     user:read / role:read / perm:read / audit:read。
 * 强行统一成任意一边都会丢东西：统一成手册词表，就与后端种子对不上；
 * 统一成后端词表，路由 meta 就与任务书示例不一致。
 * 所以这里保留「页面级用手册词表、动作级用后端词表」，中间用 PAGE_ALIASES 映射，
 * 让 hasPermission 同时接受两种写法。映射只有这一张表，改后端时改这里。
 */

/**
 * 动作级权限码：与实验五后端 PermissionCodes / permissions 表种子逐字一致。
 * 拼错一个字母不会编译报错，只会表现为“按钮永远置灰”。
 */
export const PERMISSIONS = {
  USER_READ: 'user:read',
  USER_ADD: 'user:add',
  USER_UPDATE: 'user:update',
  USER_DELETE: 'user:delete',
  /** 分配用户角色，后端归在权限管理下（perm:assign） */
  USER_ASSIGN_ROLE: 'perm:assign',

  ROLE_READ: 'role:read',
  ROLE_ADD: 'role:add',
  ROLE_UPDATE: 'role:update',
  ROLE_DELETE: 'role:delete',
  ROLE_ASSIGN_PERMISSION: 'role:assign',

  PERM_READ: 'perm:read',
  PERM_ASSIGN: 'perm:assign',

  /** 审计查看。后端 permissions 表 17 号节点 audit:read，独立于 perm:read。 */
  AUDIT_READ: 'audit:read'
}

/**
 * 页面级权限码：与实验六任务书的接口表和路由示例一致。
 * 路由 meta.permission、侧边栏、概览入口统一用这套。
 */
export const PAGE_PERMISSIONS = {
  USERS: 'user:view',
  ROLES: 'role:view',
  PERMISSIONS: 'permission:view',
  AUDIT: 'audit:view'
}

/**
 * 手册词表 → 后端权限码。
 * 后端登录只下发后端词表，前端界面按手册词表声明，靠这张表接起来。
 */
export const PAGE_ALIASES = {
  [PAGE_PERMISSIONS.USERS]: PERMISSIONS.USER_READ,
  [PAGE_PERMISSIONS.ROLES]: PERMISSIONS.ROLE_READ,
  [PAGE_PERMISSIONS.PERMISSIONS]: PERMISSIONS.PERM_READ,
  [PAGE_PERMISSIONS.AUDIT]: PERMISSIONS.AUDIT_READ
}

/** 把一个权限码解析成“后端可能下发的形态”，没有别名时原样返回。 */
export function resolvePermission(code) {
  return PAGE_ALIASES[code] || code
}

/**
 * 登录后默认落地页：按权限码挑第一个可访问页面，避免落地到无权限页再被弹回。
 * @param {string[]} codes
 */
export function firstAccessiblePath(codes) {
  if (hasPermission(codes, PAGE_PERMISSIONS.USERS)) return '/users'
  if (hasPermission(codes, PAGE_PERMISSIONS.ROLES)) return '/roles'
  if (hasPermission(codes, PAGE_PERMISSIONS.AUDIT)) return '/audit'
  if (hasPermission(codes, PAGE_PERMISSIONS.PERMISSIONS)) return '/permissions'
  return '/overview'
}

/**
 * 判断当前用户是否拥有某个权限码。
 * 同时接受后端词表（user:read）与手册词表（user:view）。
 * @param {string[]} codes 当前用户权限码集合（来自后端登录响应）
 * @param {string} required 需要的权限码
 */
export function hasPermission(codes, required) {
  if (!required) return true
  if (!Array.isArray(codes) || codes.length === 0) return false
  if (codes.includes(required)) return true
  const alias = PAGE_ALIASES[required]
  return alias ? codes.includes(alias) : false
}

/**
 * 判断是否拥有全部权限码
 */
export function hasEveryPermission(codes, requiredList) {
  if (!Array.isArray(requiredList) || requiredList.length === 0) return true
  return requiredList.every((code) => hasPermission(codes, code))
}

/**
 * 判断是否拥有任一权限码
 */
export function hasSomePermission(codes, requiredList) {
  if (!Array.isArray(requiredList) || requiredList.length === 0) return true
  return requiredList.some((code) => hasPermission(codes, code))
}

/**
 * 将扁平权限码集合转成树（仅用于 UI 展示/回显，不参与授权判断）
 * 注意：权限树本身由后端组合模式（实验二）返回，前端不做权限推导。
 * @param {Array<{id:number,parentId:number|null,permCode:string,permName:string}>} flat
 */
export function buildTreeFromFlat(flat) {
  const nodes = flat.map((item) => ({ ...item, children: [] }))
  const map = new Map(nodes.map((n) => [n.id, n]))
  const roots = []
  for (const node of nodes) {
    if (node.parentId === null || node.parentId === undefined) {
      roots.push(node)
    } else {
      const parent = map.get(node.parentId)
      if (parent) parent.children.push(node)
      else roots.push(node)
    }
  }
  return roots
}

/**
 * 收集树中被勾选节点的 id（父节点被选中时是否包含子节点由调用方决定）
 */
export function collectCheckedIds(tree, checkedIds) {
  const set = new Set(checkedIds || [])
  const result = new Set()
  const walk = (nodes) => {
    for (const node of nodes) {
      if (set.has(node.id)) result.add(node.id)
      if (node.children && node.children.length) walk(node.children)
    }
  }
  walk(tree || [])
  return [...result]
}
