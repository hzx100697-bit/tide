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

/**
 * 同类提示的节流窗口（毫秒）。
 *
 * <p>为什么必须做这件事：首页会同时发 5~6 个请求（记录、配额、字典、色盘…）。
 * 令牌一过期，这 6 个请求会各自收到 401，若每个都弹一次提示，
 * 用户看到的是整屏飘红的「未登录或登录已失效」——真正的信息（该重新登录）
 * 反而被淹没，页面还会被这些提示盖住点不了。
 *
 * <p>这不是「少提示」，而是「同一件事只说一次」。
 */
const TOAST_WINDOW_MS = 1500
const lastToastAt = new Map<string, number>()

function toastOnce(key: string, message: string) {
  const now = Date.now()
  if (now - (lastToastAt.get(key) ?? 0) < TOAST_WINDOW_MS) {
    return
  }
  lastToastAt.set(key, now)
  ElMessage.error(message)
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
    const url = error.config?.url ?? ''
    const isAuthPath = url.includes('/auth/')

    // 令牌过期：先静默刷新一次再重放原请求
    if (status === 401 && code === 'TOKEN_EXPIRED' && !isAuthPath) {
      const ok = await tryRefresh()
      if (ok && error.config) {
        error.config.headers.Authorization = `Bearer ${accessToken}`
        return instance.request(error.config)
      }
    }

    const msg = error.response?.data?.message ?? '网络异常，请稍后重试'

    /**
     * 401 分两种，处理方式必须不同：
     *
     * 1 登录/注册接口的 401 —— 是「账号或密码不正确」这类业务结果，
     *   必须把后端原话给用户，否则用户不知道是密码错了还是网络断了；
     *
     * 2 其他接口的 401 —— 是令牌失效。这时页面马上要跳登录页，
     *   逐条弹「登录已失效」既刷屏又没用，只提示一次并触发跳转。
     */
    if (status === 401) {
      if (isAuthPath) {
        toastOnce(msg, msg)
        return Promise.reject(error)
      }
      onUnauthorized?.()
      toastOnce('SESSION_EXPIRED', '登录已失效，请重新登录')
      return Promise.reject(error)
    }

    toastOnce(msg, msg)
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
