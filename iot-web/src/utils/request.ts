import axios, { AxiosError, type InternalAxiosRequestConfig } from 'axios'
import { ElMessage } from 'element-plus'

export const TOKEN_STORAGE_KEY = 'iot_web_token'
const RAW_PATHS = ['/api/collector/config']

export class ApiRequestError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: number,
    message: string,
    public readonly path: string,
  ) {
    super(message)
    this.name = 'ApiRequestError'
  }
}

const http = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL || '/api',
  timeout: 15_000,
})

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_STORAGE_KEY)
}

export function setToken(token: string | null): void {
  if (token) {
    localStorage.setItem(TOKEN_STORAGE_KEY, token)
  } else {
    localStorage.removeItem(TOKEN_STORAGE_KEY)
  }
}

http.interceptors.request.use((config: InternalAxiosRequestConfig) => {
  const token = getToken()
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

http.interceptors.response.use(
  (response) => {
    const path = response.config.url || ''
    if (RAW_PATHS.some((prefix) => path.startsWith(prefix))) {
      return response.data
    }
    const body = response.data as { code?: number; message?: string; data?: unknown } | null
    if (body && typeof body === 'object' && 'code' in body) {
      if (body.code === 0) {
        return body.data
      }
      return Promise.reject(
        new ApiRequestError(response.status, body.code ?? response.status, body.message || '请求失败', path),
      )
    }
    return response.data
  },
  (error: AxiosError<{ message?: string; status?: number; code?: number }>) => {
    const status = error.response?.status ?? 0
    const path = error.config?.url || ''
    const message = resolveErrorMessage(status, error.response?.data?.message, error.message)

    if (status === 401) {
      setToken(null)
      if (!path.includes('/auth/login') && window.location.pathname !== '/login') {
        const redirect = encodeURIComponent(window.location.pathname + window.location.search)
        window.location.href = `/login?redirect=${redirect}`
      }
    } else if (status !== 0) {
      ElMessage.error(message)
    }
    return Promise.reject(new ApiRequestError(status, error.response?.data?.code ?? status, message, path))
  },
)

function resolveErrorMessage(status: number, serverMessage?: string, fallback?: string): string {
  if (serverMessage) {
    return serverMessage
  }
  switch (status) {
    case 400:
      return '请求参数不合法'
    case 401:
      return '未登录或登录已失效，请重新登录'
    case 403:
      return '当前账号无此操作权限'
    case 404:
      return '请求的资源不存在'
    case 409:
      return '资源状态冲突，请刷新后重试'
    case 503:
      return '认证或存储服务暂不可用，请稍后重试'
    case 0:
      return '网络连接失败，请检查后端服务是否已启动'
    default:
      return fallback || '请求处理失败'
  }
}

export default http
