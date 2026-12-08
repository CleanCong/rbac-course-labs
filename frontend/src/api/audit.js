/**
 * 审计日志 API（对接实验四观察者模式产生的审计数据）
 * -------------------------------------------------------------------------
 * 后端 audit_log 只有六列：id / eventType / eventTime / operatorId /
 * operatorName / details。界面需要的“对象、结果、失败原因”等字段在这里派生，
 * 不要求后端为了展示再增加列。
 *
 * 契约：
 *   GET /api/audit/logs?page=&size=&operator=&eventType=&result=&range=&startTime=&endTime=
 *       data: { list: AuditLogDto[], total, page, size }
 *   GET /api/audit/statistics  → data: { total, success, failed }
 *   GET /api/audit/logs/{id}   → data: AuditLogDto
 */
import request from '@/utils/request'
import { isMock } from './mode'
import {
  mockGetAuditLogs,
  mockGetAuditStatistics,
  mockGetAuditLogDetail
} from './mock/adapter'

const ACTION_LABELS = {
  LOGIN_SUCCESS: '登录成功',
  LOGIN_FAILURE: '登录失败',
  ROLE_CREATE: '创建角色',
  ROLE_UPDATE: '修改角色',
  ROLE_DELETE: '删除角色',
  ROLE_ASSIGN: '分配角色',
  ROLE_REVOKE: '收回角色',
  PERMISSION_ASSIGN: '分配权限',
  PERMISSION_REVOKE: '收回权限',
  SECURITY_AUDIT: '安全校验'
}

/** 从 k=v; k=v 的 details 里取一个键，取不到返回空串。 */
function pick(details, key) {
  const match = String(details || '').match(new RegExp(`${key}=([^;]*)`))
  return match ? match[1].trim() : ''
}

/** 后端没有 result 列：安全事件看 details.result，业务事件看事件类型。 */
function resultOf(raw) {
  if (raw.result) return raw.result
  const details = String(raw.details || '')
  if (details.includes('result=ALLOWED')) return 'SUCCESS'
  if (/result=(DENIED|UNAUTHENTICATED|CHECK_FAILED)/.test(details)) return 'FAILED'
  return String(raw.eventType || '').includes('FAILURE') ? 'FAILED' : 'SUCCESS'
}

/**
 * 把后端六字段归一化成页面使用的形状。
 * 这里补的是展示字段，不是权限判断，也不是业务数据。
 */
export function normalizeAuditLog(raw) {
  if (!raw) return null
  const details = String(raw.details || '')
  const result = resultOf(raw)
  const endpoint = pick(details, 'endpoint')
  const roleName = pick(details, 'roleName')
  const username = pick(details, 'targetUsername') || pick(details, 'username')
  const action = raw.eventType === 'SECURITY_AUDIT' && endpoint
    ? `${result === 'SUCCESS' ? '放行' : '拦截'} ${endpoint}`
    : (ACTION_LABELS[raw.eventType] || raw.eventType || '操作')
  const targetName = roleName || username || '—'
  const targetType = roleName ? 'ROLE' : (username ? 'USER' : '—')

  return {
    id: raw.id,
    logCode: `AUD-${String(raw.id ?? 0).padStart(6, '0')}`,
    eventType: raw.eventType,
    eventTime: raw.eventTime,
    operatorId: raw.operatorId,
    operatorName: raw.operatorName || 'system',
    operatorEmail: '—',
    action,
    targetType,
    targetName,
    ipAddress: '—',
    result,
    description: details,
    detail: details,
    failReason: result === 'FAILED' ? details : null
  }
}

function normalizePage(data) {
  return { ...data, list: (data?.list || []).map(normalizeAuditLog) }
}

export async function getAuditLogs(params) {
  if (isMock()) {
    return normalizePage(await mockGetAuditLogs(params))
  }
  return normalizePage(await request.get('/audit/logs', { params }))
}

export async function getAuditStatistics() {
  if (isMock()) return mockGetAuditStatistics()
  return request.get('/audit/statistics')
}

export async function getAuditLogDetail(id) {
  if (isMock()) {
    return normalizeAuditLog(await mockGetAuditLogDetail(id))
  }
  return normalizeAuditLog(await request.get(`/audit/logs/${id}`))
}
