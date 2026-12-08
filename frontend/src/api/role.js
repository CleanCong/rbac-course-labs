/**
 * 角色 API（对接实验三业务层 RoleService）
 * -------------------------------------------------------------------------
 * 契约：
 *   GET    /api/roles?page=&size=&keyword=
 *          data: { list: RoleVO[], total, page, size }
 *   POST   /api/roles       body: { roleName, roleCode, description }
 *   PUT    /api/roles       body: { id, roleName, roleCode, description }
 *   DELETE /api/roles?id=   （角色仍有用户关联时后端返回业务失败）
 *   PUT    /api/roles/permissions  body: { roleId, permissionIds[] }
 *
 * RoleVO 字段对齐后端 model.Role：
 *   { id, roleName, roleCode, description, status, userCount, permissionCount, permissionIds[], createTime }
 */
import request from '@/utils/request'
import { isMock } from './mode'
import {
  mockGetRoles,
  mockCreateRole,
  mockUpdateRole,
  mockDeleteRole,
  mockAssignPermissions
} from './mock/adapter'

export function getRoles(params) {
  if (isMock()) return mockGetRoles(params)
  return request.get('/roles', { params })
}

export function createRole(payload) {
  if (isMock()) return mockCreateRole(payload)
  return request.post('/roles', payload)
}

export function updateRole(payload) {
  if (isMock()) return mockUpdateRole(payload)
  return request.put('/roles', payload)
}

export function deleteRole(id) {
  if (isMock()) return mockDeleteRole(id)
  return request.delete('/roles', { params: { id } })
}

export function assignRolePermissions(roleId, permissionIds) {
  if (isMock()) return mockAssignPermissions(roleId, permissionIds)
  return request.put('/roles/permissions', { roleId, permissionIds })
}
