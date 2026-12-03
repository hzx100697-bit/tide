import axios, { AxiosError, type AxiosInstance, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'

/**
 * 请求层（4.2 节）。
 *
 * 视图层不允许直接调 axios：否则同一接口会在多个页面各写一遍 URL 与错误处理，
 * 后端改一个字段名要全项目搜索。接口契约收敛在这一层与 api/*.ts。
 */

export interface ApiResponse<T = unknown> {
  code: string
  message: string
  data: T
  traceId: string
}

/** Access Token 存内存，不落 localStorage——localStorage 可被任意 JS 读取，XSS 直接窃取 */
let accessToken: string | null = null

export function setAccessToken(t: string | null) {
  accessToken = t
}

export function getAccessToken() {
  return accessToken
}

/** 401 时并发请求只刷新一次，其余等待复用结果 */
let refreshing: Promise<boolean> | null = null
let onUnauthorized: (() => void) | null = null

export function setUnauthorizedHandler(fn: () => void) {
  onUnauthorized = fn
}

const instance: AxiosInstance = axios.create({
  baseURL: '/api/v1',
  timeout: 60000,
  withCredentials: true // Refresh Token 在 HttpOnly Cookie 里
})

instance.interceptors.request.use((cfg: InternalAxiosRequestConfig) => {
  if (accessToken) {
    cfg.headers.Authorization = `Bearer ${accessToken}`
  }
  return cfg
})

instance.interceptors.response.use(
  (resp) => resp,
  async (error: AxiosError<ApiResponse>) => {
    const status = error.response?.status
    const code = error.response?.data?.code

    // 令牌过期：先静默刷新一次再重放原请求
    if (status === 401 && code === 'TOKEN_EXPIRED' && !error.config?.url?.includes('/auth/')) {
      const ok = await tryRefresh()
      if (ok && error.config) {
        error.config.headers.Authorization = `Bearer ${accessToken}`
        return instance.request(error.config)
      }
    }

    if (status === 401) {
      onUnauthorized?.()
    }

    const msg = error.response?.data?.message ?? '网络异常，请稍后重试'
    ElMessage.error(msg)
    return Promise.reject(error)
  }
)

async function tryRefresh(): Promise<boolean> {
  if (refreshing) return refreshing
  refreshing = axios
    .post<ApiResponse<{ accessToken: string; expiresIn: number }>>(
      '/api/v1/auth/token/refresh',
      {},
      { withCredentials: true }
    )
    .then((r) => {
      accessToken = r.data.data.accessToken
      return true
    })
    .catch(() => false)
    .finally(() => {
      refreshing = null
    })
  return refreshing
}

export async function get<T>(url: string, params?: unknown): Promise<T> {
  const r = await instance.get<ApiResponse<T>>(url, { params })
  return r.data.data
}

export async function post<T>(url: string, body?: unknown): Promise<T> {
  const r = await instance.post<ApiResponse<T>>(url, body)
  return r.data.data
}

export async function put<T>(url: string, body?: unknown): Promise<T> {
  const r = await instance.put<ApiResponse<T>>(url, body)
  return r.data.data
}

export async function patch<T>(url: string, body?: unknown): Promise<T> {
  const r = await instance.patch<ApiResponse<T>>(url, body)
  return r.data.data
}

export async function del<T>(url: string): Promise<T> {
  const r = await instance.delete<ApiResponse<T>>(url)
  return r.data.data
}

export default instance
