/**
 * Mock / 真实 API 模式开关
 * -------------------------------------------------------------------------
 * 只在这里读取 VITE_USE_MOCK，业务模块统一调用 isMock()，
 * 保证 Mock 与真实模式完全分离、可一键切换。
 */
export function isMock() {
  return String(import.meta.env.VITE_USE_MOCK ?? 'true') === 'true'
}

export const API_BASE_URL = import.meta.env.VITE_API_BASE_URL || '/api'
