import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { ElMessage } from 'element-plus'
import { dashboardApi } from '@/api/dashboard'
import { getToken } from '@/utils/request'
import { hasPerm } from '@/utils/perm'
import { useAuthStore } from '@/stores/auth'
import { DashboardWsClient } from '@/ws/dashboardClient'
import { formatTime } from '@/utils/format'
import type {
  CommandStatusResponse,
  DashboardConnectionState,
  DashboardEnvelope,
  DashboardTopicCode,
  DataPayload,
  Device,
  DeviceStatusPayload,
  RealtimeDataItem,
} from '@/types/dashboard'

export interface TrendPoint {
  timestamp: number
  time: string
  deviceId: string
  pointKey: string
  value: number
}

const MAX_TREND_POINTS = 300
const MAX_COMMANDS = 10

export const useDashboardStore = defineStore('dashboard', () => {
  const devices = ref<Device[]>([])
  const commands = ref<CommandStatusResponse[]>([])
  const deadLetterPending = ref<number | null>(null)
  const selectedDeviceId = ref('')
  const trendPoints = ref<TrendPoint[]>([])
  const loading = ref(false)
  const lastRefreshedAt = ref<number | null>(null)
  const wsState = ref<DashboardConnectionState>('disconnected')
  const wsRetryAttempt = ref(0)
  const allowedTopics = ref<DashboardTopicCode[]>([])

  let wsClient: DashboardWsClient | null = null
  let lastWsState: DashboardConnectionState = 'disconnected'

  const onlineCount = computed(() => devices.value.filter((d) => d.online === true).length)
  const offlineCount = computed(() => devices.value.filter((d) => d.online === false).length)
  const totalDeviceCount = computed(() => devices.value.length)

  async function loadSnapshot(): Promise<void> {
    loading.value = true
    try {
      const tasks: Promise<void>[] = []
      if (hasPerm('device:view')) {
        tasks.push(
          dashboardApi.listAllDevices().then((list) => {
            devices.value = list
            if (!selectedDeviceId.value && list.length > 0) {
              selectedDeviceId.value = list[0].deviceId
              wsClient?.setDeviceFilter([list[0].deviceId])
            }
          }),
        )
      } else {
        devices.value = []
      }
      if (hasPerm('command:query')) {
        tasks.push(
          dashboardApi
            .listCommands({ page: 1, size: MAX_COMMANDS, deviceId: selectedDeviceId.value || undefined })
            .then((page) => {
              commands.value = page.records
            }),
        )
      } else {
        commands.value = []
      }
      if (hasPerm('deadletter:view')) {
        tasks.push(
          dashboardApi
            .listDeadLetters({ page: 1, size: 1, status: 'PENDING' })
            .then((page) => {
              deadLetterPending.value = page.total
            }),
        )
      } else {
        deadLetterPending.value = null
      }
      await Promise.allSettled(tasks)
      lastRefreshedAt.value = Date.now()
      await loadDeviceHistory()
    } finally {
      loading.value = false
    }
  }

  async function loadDeviceHistory(): Promise<void> {
    const deviceId = selectedDeviceId.value
    if (!deviceId || !hasPerm('data:view')) {
      trendPoints.value = []
      return
    }
    const rows = await dashboardApi.getDeviceData(deviceId, { limit: 100 })
    const points = rows
      .map((row) => toTrendPoint(row.deviceId, row.pointKey, row.metricValue, row.eventTime || row.receivedAt))
      .filter((point): point is TrendPoint => point !== null)
    trendPoints.value = mergeTrendPoints([], points)
  }

  async function selectDevice(deviceId: string): Promise<void> {
    if (selectedDeviceId.value === deviceId) return
    selectedDeviceId.value = deviceId
    wsClient?.setDeviceFilter(deviceId ? [deviceId] : [])
    try {
      await Promise.all([loadDeviceHistory(), refreshCommands()])
    } catch {
      // Axios 拦截器已统一提示，保留当前筛选状态
    }
  }

  async function refreshCommands(): Promise<void> {
    if (!hasPerm('command:query')) {
      commands.value = []
      return
    }
    const page = await dashboardApi.listCommands({
      page: 1,
      size: MAX_COMMANDS,
      deviceId: selectedDeviceId.value || undefined,
    })
    commands.value = page.records
  }

  function connectWs(): void {
    if (wsClient || !getToken()) return
    wsClient = new DashboardWsClient({
      getToken,
      onStateChange: (state, retry) => {
        wsState.value = state
        wsRetryAttempt.value = retry
        // 断线重连成功后用 REST 快照补齐断线期间的数据；首次连接由页面 refresh() 负责
        if (state === 'connected' && lastWsState !== 'connected' && retry > 0) {
          void loadSnapshot().catch(() => {
            // Axios 拦截器已统一提示，保留现有实时数据
          })
        }
        lastWsState = state
      },
      onMessage: (message) => handleWsMessage(message),
      onAuthExpired: (reason) => {
        disconnectWs()
        useAuthStore().clear()
        ElMessage.error(reason)
        const redirect = encodeURIComponent(window.location.pathname + window.location.search)
        window.location.href = `/login?redirect=${redirect}`
      },
    })
    wsClient.setDeviceFilter(selectedDeviceId.value ? [selectedDeviceId.value] : [])
    wsClient.start()
  }

  function disconnectWs(): void {
    wsClient?.stop()
    wsClient = null
    wsState.value = 'disconnected'
    wsRetryAttempt.value = 0
    allowedTopics.value = []
    lastWsState = 'disconnected'
  }

  function reset(): void {
    disconnectWs()
    devices.value = []
    commands.value = []
    deadLetterPending.value = null
    trendPoints.value = []
    selectedDeviceId.value = ''
    lastRefreshedAt.value = null
  }

  function handleWsMessage(message: DashboardEnvelope): void {
    switch (message.type) {
      case 'welcome': {
        const payload = message.payload as { allowedTopics?: DashboardTopicCode[] } | null
        allowedTopics.value = payload?.allowedTopics ?? []
        break
      }
      case 'data':
        appendData(message.payload as DataPayload)
        break
      case 'device_status':
        applyDeviceStatus(message.payload as DeviceStatusPayload)
        break
      case 'command_status':
        applyCommandStatus(message.payload as CommandStatusResponse)
        break
      case 'error': {
        const payload = message.payload as { code?: string; message?: string } | null
        ElMessage.warning(`看板消息：${payload?.message || payload?.code || '未知错误'}`)
        break
      }
      default:
        break
    }
  }

  function appendData(payload: DataPayload): void {
    if (!payload || !Array.isArray(payload.items)) return
    const incoming: TrendPoint[] = []
    for (const item of payload.items as RealtimeDataItem[]) {
      if (selectedDeviceId.value && item.deviceId !== selectedDeviceId.value) continue
      const point = toTrendPoint(
        item.deviceId,
        item.pointKey,
        item.value,
        item.eventTime || item.receivedAt,
      )
      if (point) incoming.push(point)
    }
    if (incoming.length > 0) {
      trendPoints.value = mergeTrendPoints(trendPoints.value, incoming)
    }
  }

  function applyDeviceStatus(payload: DeviceStatusPayload): void {
    if (!payload?.deviceId) return
    const index = devices.value.findIndex((d) => d.deviceId === payload.deviceId)
    if (index >= 0) {
      devices.value = devices.value.map((d, i) =>
        i === index
          ? {
              ...d,
              online: payload.online,
              reachable: payload.reachable ?? d.reachable,
              offlineReason: payload.offlineReason ?? null,
              collectorId: payload.collectorId ?? d.collectorId,
              offlineAt: payload.online ? null : payload.changedAt ?? d.offlineAt,
              lastHeartbeatAt: payload.online ? payload.changedAt ?? d.lastHeartbeatAt : d.lastHeartbeatAt,
            }
          : d,
      )
      return
    }
    if (hasPerm('device:view')) {
      const now = payload.changedAt ?? formatTime(new Date().toISOString())
      devices.value = [
        {
          id: -Date.now(),
          deviceId: payload.deviceId,
          deviceName: null,
          protocol: null,
          host: null,
          port: null,
          slaveId: null,
          enabled: null,
          online: payload.online,
          reachable: payload.reachable,
          offlineReason: payload.offlineReason,
          collectorId: payload.collectorId,
          lastHeartbeatAt: payload.online ? now : null,
          lastCollectSuccessAt: null,
          offlineAt: payload.online ? null : now,
          description: null,
          createdAt: null,
          updatedAt: now,
        },
        ...devices.value,
      ]
    }
  }

  function applyCommandStatus(payload: CommandStatusResponse): void {
    if (!payload?.commandId) return
    if (selectedDeviceId.value && payload.deviceId !== selectedDeviceId.value) return
    const index = commands.value.findIndex((c) => c.commandId === payload.commandId)
    if (index >= 0) {
      commands.value = commands.value.map((c, i) => (i === index ? payload : c))
    } else {
      commands.value = [payload, ...commands.value].slice(0, MAX_COMMANDS)
    }
  }

  return {
    devices,
    commands,
    deadLetterPending,
    selectedDeviceId,
    trendPoints,
    loading,
    lastRefreshedAt,
    wsState,
    wsRetryAttempt,
    allowedTopics,
    onlineCount,
    offlineCount,
    totalDeviceCount,
    loadSnapshot,
    loadDeviceHistory,
    selectDevice,
    refreshCommands,
    connectWs,
    disconnectWs,
    reset,
    handleWsMessage,
  }
})

function toTrendPoint(
  deviceId: string,
  pointKey: string,
  value: number | string | null,
  time: string | null,
): TrendPoint | null {
  if (!deviceId || !pointKey || value === null || value === undefined || !time) return null
  const numeric = typeof value === 'number' ? value : Number(value)
  if (!Number.isFinite(numeric)) return null
  const timestamp = Date.parse(time.replace(' ', 'T'))
  if (Number.isNaN(timestamp)) return null
  return { timestamp, time: formatTime(time), deviceId, pointKey, value: numeric }
}

function mergeTrendPoints(current: TrendPoint[], incoming: TrendPoint[]): TrendPoint[] {
  const map = new Map<string, TrendPoint>()
  for (const p of [...current, ...incoming]) {
    map.set(`${p.deviceId}|${p.pointKey}|${p.timestamp}`, p)
  }
  return Array.from(map.values())
    .sort((a, b) => a.timestamp - b.timestamp)
    .slice(-MAX_TREND_POINTS)
}
