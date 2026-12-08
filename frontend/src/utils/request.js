/**
 * Axios 统一封装
 * -------------------------------------------------------------------------
 * 职责：
 *   1. 统一 BaseURL（来自环境变量 VITE_API_BASE_URL，禁止业务层硬编码）
 *   2. 请求拦截器自动附加 JWT：Authorization: Bearer <token>
 *   3. 响应拦截器统一处理 { success, data, message } 契约
 *   4. 统一错误分类：401 登录过期 / 403 权限不足 / 500 服务器错误 / 业务失败
 *
 * 约定：
 *   - 成功响应：{ success: true, data: any, message?: string }
 *   - 失败响应：{ success: false, data: null, message: string, code?: string|number }
 *   - 分页参数：page（从 1 开始）、size
 *   - 所有字段 camelCase
 */
import axios from 'axios'
import { ElMessage } from 'element-plus'

export const TOKEN_STORAGE_KEY = 'rbac_token'
export const USER_STORAGE_KEY = 'rbac_user'

/** 读取本地 Token（HttpOnly Cookie 场景可改为从内存读取） */
export function getToken() {
  return localStorage.getItem(TOKEN_STORAGE_KEY) || ''
}

export function setToken(token) {
  if (token) localStorage.setItem(TOKEN_STORAGE_KEY, token)
  else localStorage.removeItem(TOKEN_STORAGE_KEY)
}

export function clearAuth() {
  localStorage.removeItem(TOKEN_STORAGE_KEY)
  localStorage.removeItem(USER_STORAGE_KEY)
}

/**
 * 401 时的跳转处理：避免 request.js 直接依赖 router（循环依赖），
 * 由 main.js 注入具体实现。
 */
let unauthorizedHandler = () => {}
export function onUnauthorized(handler) {
  unauthorizedHandler = handler
}

const service = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 15000,
  headers: { 'Content-Type': 'application/json' }
})

/* ---------------- 请求拦截器：附加 JWT ---------------- */
service.interceptors.request.use(
  (config) => {
    const token = getToken()
    if (token) {
      config.headers.Authorization = `Bearer ${token}`
    }
    return config
  },
  (error) => Promise.reject(error)
)

/* ---------------- 响应拦截器：统一处理业务与 HTTP 错误 ---------------- */
service.interceptors.response.use(
  (response) => {
    const body = response.data

    // 兼容后端直接返回裸数据（无 success 包装）的情况
    if (body === null || typeof body !== 'object' || !('success' in body)) {
      return body
    }

    if (body.success === true) {
      return body.data
    }

    // success=false 的业务失败
    ElMessage.error(body.message || '操作失败')
    return Promise.reject(
      Object.assign(new Error(body.message || '操作失败'), {
        isBusinessError: true,
        code: body.code
      })
    )
  },
  (error) => {
    const { response } = error

    if (!response) {
      ElMessage.error('网络异常，请检查服务是否可用')
      return Promise.reject(error)
    }

    const { status, data } = response
    const serverMessage = data && data.message ? data.message : ''

    switch (status) {
      case 401: {
        // 登录过期：清理认证状态并跳转登录页
        clearAuth()
        ElMessage.error(serverMessage || '登录已过期，请重新登录')
        unauthorizedHandler()
        break
      }
      case 403: {
        ElMessage.error(serverMessage || '权限不足')
        break
      }
      case 500:
      case 502:
      case 503: {
        ElMessage.error(serverMessage || '服务器错误，请稍后重试')
        break
      }
      default: {
        ElMessage.error(serverMessage || `请求失败（${status}）`)
      }
    }

    return Promise.reject(error)
  }
)

export default service
