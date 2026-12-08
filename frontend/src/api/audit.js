/**
 * 审计日志 API（对接实验四观察者模式产生的审计数据）
 * -------------------------------------------------------------------------
 * 契约：
 *   GET /api/audit/logs?page=&size=&operator=&eventType=&result=&range=&startTime=&endTime=
 *       data: { list: AuditLogVO[], total, page, size }
 *   GET /api/audit/statistics  → data: { total, success, failed }
 *   GET /api/audit/logs/{id}   → data: AuditLogVO
 *
 * AuditLogVO 字段对齐后端 model.AuditLog，并补充前端展示所需字段：
 *   { id, logCode, eventType, eventTime, operatorId, operatorName, operatorEmail,
 *     action, targetType, targetName, ipAddress, result: 'SUCCESS'|'FAILED',
 *     description, detail, failReason }
 *
 * eventType 建议取值：USER_MANAGEMENT | ROLE_MANAGEMENT | PERMISSION | AUTH
 * 列表必须按 eventTime 倒序（最新在最上方）。
 */
import request from '@/utils/request'
import { isMock } from './mode'
import {
  mockGetAuditLogs,
  mockGetAuditStatistics,
  mockGetAuditLogDetail
} from './mock/adapter'

export function getAuditLogs(params) {
  if (isMock()) return mockGetAuditLogs(params)
  return request.get('/audit/logs', { params })
}

export function getAuditStatistics() {
  if (isMock()) return mockGetAuditStatistics()
  return request.get('/audit/statistics')
}

export function getAuditLogDetail(id) {
  if (isMock()) return mockGetAuditLogDetail(id)
  return request.get(`/audit/logs/${id}`)
}
