import type {
  DashboardClientFrame,
  DashboardConnectionState,
  DashboardEnvelope,
} from '@/types/dashboard'

export interface DashboardClientOptions {
  url?: string
  getToken: () => string | null
  onStateChange?: (state: DashboardConnectionState, retryAttempt: number) => void
  onMessage?: (message: DashboardEnvelope) => void
  onAuthExpired?: (reason: string) => void
}

const CLOSE_AUTH_FAILED = 4001
const CLOSE_AUTH_TIMEOUT = 4002
const CLOSE_TOKEN_EXPIRED = 4003

const DEFAULT_BASE_DELAY_MS = 1000
const DEFAULT_MAX_DELAY_MS = 30_000
const PING_INTERVAL_MS = 25_000
const PONG_TIMEOUT_MS = 15_000
const HEARTBEAT_TICK_MS = 5_000

/**
 * 原生 WebSocket 看板客户端。
 * <p>仅依赖浏览器原生 WebSocket：握手 query token 认证、指数退避重连（含抖动）、
 * 心跳保活与按设备过滤。认证失效类关闭码为终态，不无意义重连。</p>
 */
export class DashboardWsClient {
  private socket: WebSocket | null = null
  private state: DashboardConnectionState = 'disconnected'
  private retryAttempt = 0
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null
  private heartbeatTimer: ReturnType<typeof setInterval> | null = null
  private stopped = true
  private deviceFilter: string[] = []
  private lastPingAt = 0
  private lastPongAt = 0

  private readonly url: string
  private readonly getToken: () => string | null
  private readonly onStateChange?: (state: DashboardConnectionState, retryAttempt: number) => void
  private readonly onMessage?: (message: DashboardEnvelope) => void
  private readonly onAuthExpired?: (reason: string) => void

  constructor(options: DashboardClientOptions) {
    this.url = resolveWsUrl(options.url || import.meta.env.VITE_WS_URL || '/ws/dashboard')
    this.getToken = options.getToken
    this.onStateChange = options.onStateChange
    this.onMessage = options.onMessage
    this.onAuthExpired = options.onAuthExpired
  }

  getState(): DashboardConnectionState {
    return this.state
  }

  getRetryAttempt(): number {
    return this.retryAttempt
  }

  isConnected(): boolean {
    return this.state === 'connected' && this.socket?.readyState === WebSocket.OPEN
  }

  start(): void {
    if (!this.stopped) return
    this.stopped = false
    this.retryAttempt = 0
    this.connect()
  }

  stop(): void {
    this.stopped = true
    this.clearTimers()
    if (this.socket) {
      const socket = this.socket
      this.socket = null
      socket.onopen = null
      socket.onmessage = null
      socket.onerror = null
      socket.onclose = null
      if (socket.readyState === WebSocket.OPEN || socket.readyState === WebSocket.CONNECTING) {
        socket.close(1000, 'client stop')
      }
    }
    this.setState('disconnected')
  }

  /**
   * 切换按设备过滤：空数组重置为不过滤；非空则先重置再订阅，避免多次切换累积。
   */
  setDeviceFilter(deviceIds: string[]): void {
    this.deviceFilter = [...new Set(deviceIds.filter((id) => Boolean(id)))]
    if (this.isConnected()) {
      this.applyDeviceFilter()
    }
  }

  private connect(): void {
    if (this.stopped) return
    const token = this.getToken()
    if (!token) {
      this.setState('disconnected')
      return
    }
    const separator = this.url.includes('?') ? '&' : '?'
    const socket = new WebSocket(`${this.url}${separator}token=${encodeURIComponent(token)}`)
    this.socket = socket
    this.setState(this.retryAttempt > 0 ? 'reconnecting' : 'connecting')

    socket.onopen = () => {
      if (this.socket !== socket) return
      this.retryAttempt = 0
      const now = Date.now()
      this.lastPingAt = now
      this.lastPongAt = now
      this.setState('connected')
      if (this.deviceFilter.length > 0) {
        this.applyDeviceFilter()
      }
      this.startHeartbeat()
    }

    socket.onmessage = (event: MessageEvent) => {
      if (this.socket !== socket || typeof event.data !== 'string') return
      let envelope: DashboardEnvelope
      try {
        envelope = JSON.parse(event.data) as DashboardEnvelope
      } catch {
        return
      }
      if (envelope.type === 'pong') {
        this.lastPongAt = Date.now()
      }
      if (envelope.type === 'error') {
        const authError = getTerminalAuthError(envelope.payload)
        if (authError) {
          this.expireAuth(authError)
          return
        }
      }
      this.onMessage?.(envelope)
    }

    socket.onerror = () => {
      // 浏览器 WebSocket 规范下 onerror 后必触发 onclose，重连统一在 onclose 处理
    }

    socket.onclose = (event: CloseEvent) => {
      if (this.socket !== socket) return
      this.socket = null
      this.stopHeartbeat()
      if (this.stopped) {
        this.setState('disconnected')
        return
      }
      if (event.code === CLOSE_AUTH_FAILED || event.code === CLOSE_TOKEN_EXPIRED) {
        this.expireAuth('登录已失效，请重新登录')
        return
      }
      if (event.code === CLOSE_AUTH_TIMEOUT) {
        // 首帧认证超时属于瞬时故障，允许按退避重试
        this.scheduleReconnect()
        return
      }
      this.scheduleReconnect()
    }
  }

  private applyDeviceFilter(): void {
    this.send({ type: 'unsubscribe', deviceIds: [] })
    if (this.deviceFilter.length > 0) {
      this.send({ type: 'subscribe', deviceIds: this.deviceFilter })
    }
  }

  private send(frame: DashboardClientFrame): void {
    if (!this.isConnected()) return
    try {
      this.socket?.send(JSON.stringify(frame))
    } catch {
      // 发送失败由 onclose / 心跳看门狗触发重连，不在 UI 线程抛出
    }
  }

  private startHeartbeat(): void {
    this.stopHeartbeat()
    this.heartbeatTimer = setInterval(() => {
      if (!this.isConnected()) {
        this.stopHeartbeat()
        return
      }
      const now = Date.now()
      if (now - this.lastPingAt >= PING_INTERVAL_MS) {
        this.lastPingAt = now
        this.send({ type: 'ping' })
      }
      if (now - this.lastPongAt > PING_INTERVAL_MS + PONG_TIMEOUT_MS) {
        this.socket?.close(4000, 'pong timeout')
      }
    }, HEARTBEAT_TICK_MS)
  }

  private stopHeartbeat(): void {
    if (this.heartbeatTimer) {
      clearInterval(this.heartbeatTimer)
      this.heartbeatTimer = null
    }
  }

  private scheduleReconnect(): void {
    if (this.stopped || !this.getToken()) {
      this.setState('disconnected')
      return
    }
    const exponential = Math.min(DEFAULT_MAX_DELAY_MS, DEFAULT_BASE_DELAY_MS * 2 ** this.retryAttempt)
    const jitter = Math.floor(Math.random() * exponential * 0.2)
    const delay = exponential + jitter
    this.retryAttempt++
    this.setState('reconnecting')
    this.reconnectTimer = setTimeout(() => {
      this.reconnectTimer = null
      this.connect()
    }, delay)
  }

  private expireAuth(reason: string): void {
    this.stopped = true
    this.clearTimers()
    if (this.socket) {
      const socket = this.socket
      this.socket = null
      socket.onclose = null
      try {
        if (socket.readyState === WebSocket.OPEN || socket.readyState === WebSocket.CONNECTING) {
          socket.close(CLOSE_AUTH_FAILED, reason)
        }
      } catch {
        // CONNECTING 状态下部分浏览器禁止 close，忽略即可
      }
    }
    this.setState('disconnected')
    this.onAuthExpired?.(reason)
  }

  private clearTimers(): void {
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer)
      this.reconnectTimer = null
    }
    this.stopHeartbeat()
  }

  private setState(next: DashboardConnectionState): void {
    if (this.state === next) return
    this.state = next
    this.onStateChange?.(next, this.retryAttempt)
  }
}

function resolveWsUrl(raw: string): string {
  if (/^wss?:\/\//i.test(raw)) return raw
  const protocol = window.location.protocol === 'https:' ? 'wss:' : 'ws:'
  return `${protocol}//${window.location.host}${raw.startsWith('/') ? '' : '/'}${raw}`
}

function getTerminalAuthError(payload: unknown): string | null {
  if (!payload || typeof payload !== 'object') return null
  const { code, message } = payload as { code?: unknown; message?: unknown }
  if (code !== 'AUTH_FAILED' && code !== 'TOKEN_EXPIRED') return null
  return typeof message === 'string' && message ? message : '看板认证失效'
}
