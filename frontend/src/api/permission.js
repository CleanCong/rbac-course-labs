/**
 * 权限 API（对接实验二组合模式返回的权限树）
 * -------------------------------------------------------------------------
 * 契约：
 *   GET /api/permissions/tree
 *       data: PermissionNode[]
 *       PermissionNode = {
 *         id, parentId, permCode, permName, resource, action, overrideParent,
 *         children?: PermissionNode[]
 *       }
 *
 * 注意：权限树由后端组合模式（PermissionComponent，透明式/安全式）构建返回，
 * 前端只负责渲染与勾选回显，不在本地推导权限继承关系。
 */
import request from '@/utils/request'
import { isMock } from './mode'
import { mockGetPermissionTree } from './mock/adapter'

export function getPermissionTree() {
  if (isMock()) return mockGetPermissionTree()
  return request.get('/permissions/tree')
}
