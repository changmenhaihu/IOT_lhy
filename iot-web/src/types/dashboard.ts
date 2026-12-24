/**
 * 看板 REST 与 WebSocket 契约类型。
 * 字段对齐 iot-platform 后端实体/DTO，时间字段为 Jackson 默认 ISO-8601 字符串，
 * WS 信封 timestamp 为服务端 epoch 毫秒。
 */

export interface Device {
  id: number
  deviceId: string
  deviceName: string | null
  protocol: string | null
  host: string | null
  port: number | null
  slaveId: number | null
  enabled: boolean | null
  online: boolean | null
  reachable: boolean | null
  lastHeartbeatAt: string | null
  lastCollectSuccessAt: string | null
  offlineAt: string | null
  offlineReason: string | null
  collectorId: string | null
  description: string | null
  createdAt: string | null
  updatedAt: string | null
}

export interface DeviceData {
  id: number
  deviceId: string
  pointKey: string
  metricValue: number | null
  eventTime: string | null
  receivedAt: string | null
}

export interface CommandStatusResponse {
  commandId: string
  deviceId: string
  pointKey: string
  value: number | string | null
  status: string
  attempt: number
  maxAttempts: number
  errorCode: string | null
  errorMessage: string | null
  lateAck: boolean
  createdAt: string | null
  lastSentAt: string | null
  ackedAt: string | null
  timeoutAt: string | null
}

export interface DeadLetterResponse {
  id: number
  deviceId: string
  pointKey: string
  metricValue: number | null
  eventTime: string | null
  receivedAt: string | null
  errorType: string | null
  error: string | null
  attempts: number
  status: string
  replayCount: number
  replayable: boolean
  lastError: string | null
  lastReplayedAt: string | null
  resolvedAt: string | null
  createdAt: string | null
  updatedAt: string | null
}

export type DashboardTopicCode = 'data' | 'device_status' | 'command_status'

export type DashboardFrameType =
  | 'welcome'
  | 'subscribed'
  | 'unsubscribed'
  | 'pong'
  | 'error'
  | 'data'
  | 'device_status'
  | 'command_status'

export interface DashboardEnvelope<T = unknown> {
  type: DashboardFrameType | string
  timestamp: number
  payload: T
}

export interface FilterPayload {
  deviceIds: string[]
  topics: DashboardTopicCode[]
}

export interface WelcomePayload extends FilterPayload {
  sessionId: string
  username: string
  allowedTopics: DashboardTopicCode[]
}

export interface ErrorPayload {
  code: string
  message: string
}

export interface RealtimeDataItem {
  deviceId: string
  pointKey: string
  value: number | null
  eventTime: string | null
  receivedAt: string | null
}

export interface DataPayload {
  deviceId: string
  items: RealtimeDataItem[]
}

export interface DeviceStatusPayload {
  deviceId: string
  online: boolean
  reachable: boolean | null
  offlineReason: string | null
  collectorId: string | null
  changedAt: string | null
}

export interface DashboardClientFrame {
  type: 'auth' | 'subscribe' | 'unsubscribe' | 'ping'
  token?: string
  deviceIds?: string[]
  types?: DashboardTopicCode[]
}

export type DashboardConnectionState = 'disconnected' | 'connecting' | 'connected' | 'reconnecting' | 'stopped'
