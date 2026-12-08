/**
 * 认证状态（Pinia）
 * -------------------------------------------------------------------------
 * 只保存「登录态 + 后端下发的权限码」，不保存任何推导出的权限。
 * 401 时由 request.js 调用 resetAuth() 清理状态。
 */
import { defineStore } from 'pinia'
import { login as loginApi, logout as logoutApi } from '@/api/auth'
import {
  getToken,
  setToken,
  clearAuth,
  TOKEN_STORAGE_KEY,
  USER_STORAGE_KEY
} from '@/utils/request'
import { hasPermission } from '@/utils/permission'

function readUser() {
  try {
    const raw = localStorage.getItem(USER_STORAGE_KEY)
    return raw ? JSON.parse(raw) : null
  } catch {
    return null
  }
}

export const useAuthStore = defineStore('auth', {
  state: () => ({
    token: getToken(),
    user: readUser(),
    /** 后端下发的权限码数组（唯一权限来源） */
    permissions: readUser()?.permissions || []
  }),

  getters: {
    isLoggedIn: (state) => Boolean(state.token),
    displayName: (state) => state.user?.username || '',
    displayEmail: (state) => state.user?.email || '',
    roleLabel: (state) => {
      const role = state.user?.roles?.[0]
      if (!role) return '—'
      return role.roleName || role.roleCode || '—'
    }
  },

  actions: {
    /**
     * 登录：成功后保存 token / 用户 / 权限码
     * @param {{username:string,password:string}} payload
     */
    async login(payload) {
      const data = await loginApi(payload)
      const token = data?.token || ''
      const user = data?.user || null
      const permissions = data?.permissions || []

      setToken(token)
      localStorage.setItem(
        USER_STORAGE_KEY,
        JSON.stringify({ ...(user || {}), permissions })
      )

      this.token = token
      this.user = user
      this.permissions = permissions
      return data
    },

    async logout() {
      try {
        await logoutApi()
      } catch {
        // 后端不可用时也要能登出本地状态
      }
      this.resetAuth()
    },

    /** 清理认证状态（401 或主动登出时调用） */
    resetAuth() {
      clearAuth()
      this.token = ''
      this.user = null
      this.permissions = []
    },

    /** 判断是否拥有某权限码（仅用于 UI） */
    can(code) {
      return hasPermission(this.permissions, code)
    },

    canAny(codes) {
      return codes.some((code) => this.can(code))
    },

    canAll(codes) {
      return codes.every((code) => this.can(code))
    }
  }
})

export { TOKEN_STORAGE_KEY }
