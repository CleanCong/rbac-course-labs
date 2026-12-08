/**
 * 认证 API
 * -------------------------------------------------------------------------
 * 契约：
 *   POST /api/auth/login
 *     body: { username, password }
 *     data: { token, user: { id, username, email, status, roles[] }, permissions: string[] }
 *   POST /api/auth/logout
 *   GET  /api/auth/profile  → data: { user, permissions }
 *
 * 说明：permissions 由后端（实验五代理层的 getPermissionCodes）返回，
 * 前端仅用于 UI 显隐/禁用，不参与任何授权决策。
 */
import request from '@/utils/request'
import { isMock } from './mode'
import { mockLogin, mockLogout } from './mock/adapter'

export function login(payload) {
  if (isMock()) return mockLogin(payload)
  return request.post('/auth/login', payload)
}

export function logout() {
  if (isMock()) return mockLogout()
  return request.post('/auth/logout')
}

export function fetchProfile() {
  if (isMock()) return Promise.resolve({ success: true, data: null, message: 'mock: profile 已由本地缓存提供' })
  return request.get('/auth/profile')
}
