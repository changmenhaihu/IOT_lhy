import type { Device, DeviceData } from '@/types/dashboard'

export type { Device, DeviceData }

export interface DeviceStatusHistory {
  id: number
  deviceId: string
  online: boolean
  reachable: boolean | null
  offlineReason: string | null
  collectorId: string | null
  changedAt: string | null
  createdAt: string | null
}

export interface DevicePoint {
  id: number
  deviceId: string
  pointKey: string
  pointName: string
  registerAddress: number
  registerCount: number | null
  dataType: string | null
  byteOrder: string | null
  scaleFactor: number | string | null
  valueOffset: number | string | null
  unit: string | null
  writable: boolean | null
  enabled: boolean | null
  createdAt: string | null
  updatedAt: string | null
}

export interface CollectionTask {
  id: number
  taskName: string
  deviceId: string
  startAddress: number
  registerCount: number
  pollIntervalMs: number | null
  enabled: boolean | null
  description: string | null
  createdAt: string | null
  updatedAt: string | null
}

export interface DeviceCreateRequest {
  deviceId: string
  deviceName: string
  protocol?: string | null
  host: string
  port?: number | null
  slaveId?: number | null
  enabled?: boolean | null
  description?: string | null
}

export interface DeviceUpdateRequest {
  deviceName: string
  protocol?: string | null
  host: string
  port?: number | null
  slaveId?: number | null
  enabled?: boolean | null
  description?: string | null
}

export interface DevicePointCreateRequest {
  pointKey: string
  pointName: string
  registerAddress: number
  registerCount?: number | null
  dataType?: string | null
  byteOrder?: string | null
  scaleFactor?: number | null
  valueOffset?: number | null
  unit?: string | null
  writable?: boolean | null
  enabled?: boolean | null
}

export interface DevicePointUpdateRequest {
  pointName: string
  registerAddress: number
  registerCount?: number | null
  dataType?: string | null
  byteOrder?: string | null
  scaleFactor?: number | null
  valueOffset?: number | null
  unit?: string | null
  writable?: boolean | null
  enabled?: boolean | null
}

export interface CollectionTaskRequest {
  taskName: string
  startAddress: number
  registerCount: number
  pollIntervalMs?: number | null
  enabled?: boolean | null
  description?: string | null
}

export interface PointControlRequest {
  value: number
}

export interface PointControlResponse {
  commandId: string
  deviceId: string
  pointKey: string
  value: number | string
  status: string
  attempt: number
  topic: string | null
}

export interface DeadLetterReplayResponse {
  id: number
  deviceId: string
  pointKey: string
  status: string
  success: boolean
  replayCount: number
  error: string | null
}

export interface DeadLetterBatchReplayRequest {
  ids?: number[] | null
  deviceId?: string | null
  errorType?: string | null
  limit?: number | null
}

export interface DeadLetterBatchReplayResponse {
  requested: number
  succeeded: number
  failed: number
  abandoned: number
  skipped: number
  results: DeadLetterReplayResponse[]
}
