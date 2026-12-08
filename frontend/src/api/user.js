/**
 * 用户 API（对接实验三业务层 UserService）
 * -------------------------------------------------------------------------
 * 契约（全部 camelCase；分页 page 从 1 开始，size 为每页条数）：
 *   GET    /api/users?page=&size=&keyword=
 *          data: { list: UserVO[], total, page, size }
 *   POST   /api/users
 *          body: { username, email, password, roleIds[], status }
 *   PUT    /api/users
 *          body: { id, username, email, roleIds[], status }
 *   DELETE /api/users?id=   （或 /api/users/{id}）
 *   PUT    /api/users/roles  body: { userId, roleIds[] }
 *
 * UserVO 字段对齐后端 model.User：
 *   { id, username, email, status: 'ENABLED'|'DISABLED', roleIds[], roleNames[], createTime }
 *
 * 授权由后端代理层（实验五 @RequiresPermission）负责，
 * 前端仅在 UI 上依据权限码禁用按钮。
 */
import request from '@/utils/request'
import { isMock } from './mode'
import {
  mockGetUsers,
  mockCreateUser,
  mockUpdateUser,
  mockDeleteUser,
  mockAssignRoles
} from './mock/adapter'

export function getUsers(params) {
  if (isMock()) return mockGetUsers(params)
  return request.get('/users', { params })
}

export function createUser(payload) {
  if (isMock()) return mockCreateUser(payload)
  return request.post('/users', payload)
}

export function updateUser(payload) {
  if (isMock()) return mockUpdateUser(payload)
  return request.put('/users', payload)
}

export function deleteUser(id) {
  if (isMock()) return mockDeleteUser(id)
  return request.delete('/users', { params: { id } })
}

export function assignUserRoles(userId, roleIds) {
  if (isMock()) return mockAssignRoles(userId, roleIds)
  return request.put('/users/roles', { userId, roleIds })
}
