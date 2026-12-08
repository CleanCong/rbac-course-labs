/**
 * 权限码工具
 * -------------------------------------------------------------------------
 * 设计原则（实验五/六要求）：
 *   前端只负责「根据后端返回的权限码」决定 UI 的显示 / 禁用，
 *   不做任何授权决策，也不通过角色名去推导权限。
 *   真正的安全校验在实验五的后端代理层（@RequiresPermission）。
 */

/**
 * 权限码常量：与实验五后端 PermissionCodes / permissions 表种子逐字一致。
 * 改这里之前先对后端确认，拼错一个字母不会编译报错，只会表现为“按钮永远置灰”。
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
  /**
   * 审计日志查看。后端目前没有 audit:read，暂借「查看权限」；
   * 后端补上审计权限码之后，只改这一处即可。
   */
  AUDIT_READ: 'perm:read'
}

/**
 * 登录后默认落地页：按权限码挑第一个可访问页面，避免落地到无权限页再被弹回。
 * @param {string[]} codes
 */
export function firstAccessiblePath(codes) {
  if (hasPermission(codes, PERMISSIONS.USER_READ)) return '/users'
  if (hasPermission(codes, PERMISSIONS.ROLE_READ)) return '/roles'
  if (hasPermission(codes, PERMISSIONS.AUDIT_READ)) return '/audit'
  if (hasPermission(codes, PERMISSIONS.PERM_READ)) return '/permissions'
  return '/overview'
}

/**
 * 判断当前用户是否拥有某个权限码
 * @param {string[]} codes 当前用户权限码集合（来自后端登录响应）
 * @param {string} required 需要的权限码
 */
export function hasPermission(codes, required) {
  if (!required) return true
  if (!Array.isArray(codes) || codes.length === 0) return false
  return codes.includes(required)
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
