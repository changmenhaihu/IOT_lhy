import http from '@/utils/request'
import type {
  CommandStatusResponse,
  DeadLetterResponse,
  Device,
  DeviceData,
} from '@/types/dashboard'
import type { PageResult } from '@/types/api'

const MAX_PAGE_SIZE = 100
const MAX_PAGES = 20

export interface CommandQuery {
  page?: number
  size?: number
  deviceId?: string
  status?: string
}

export interface DeadLetterQuery {
  page?: number
  size?: number
  deviceId?: string
  errorType?: string
  status?: string
}

export interface DeviceDataQuery {
  pointKey?: string
  from?: string
  to?: string
  limit?: number
}

export const dashboardApi = {
  listDevices(page = 1, size = MAX_PAGE_SIZE): Promise<PageResult<Device>> {
    return http.get<PageResult<Device>>('/devices', { params: { page, size } }) as unknown as Promise<PageResult<Device>>
  },

  /**
   * 后端设备列表仅支持 page/size，无服务端关键字搜索；
   * 为准确统计在线/离线数量，按 size=100 翻页拉取，最多 20 页防止失控。
   */
  async listAllDevices(): Promise<Device[]> {
    const all: Device[] = []
    for (let page = 1; page <= MAX_PAGES; page++) {
      const result = await this.listDevices(page, MAX_PAGE_SIZE)
      all.push(...result.records)
      if (all.length >= result.total || result.records.length < MAX_PAGE_SIZE) {
        break
      }
    }
    return all
  },

  listCommands(query: CommandQuery = {}): Promise<PageResult<CommandStatusResponse>> {
    return http.get<PageResult<CommandStatusResponse>>('/commands', {
      params: { page: 1, size: 20, ...query },
    }) as unknown as Promise<PageResult<CommandStatusResponse>>
  },

  listDeadLetters(query: DeadLetterQuery = {}): Promise<PageResult<DeadLetterResponse>> {
    return http.get<PageResult<DeadLetterResponse>>('/dead-letters', {
      params: { page: 1, size: 1, ...query },
    }) as unknown as Promise<PageResult<DeadLetterResponse>>
  },

  getDeviceData(deviceId: string, query: DeviceDataQuery = {}): Promise<DeviceData[]> {
    return http.get<DeviceData[]>(`/devices/${encodeURIComponent(deviceId)}/data`, {
      params: { limit: 100, ...query },
    }) as unknown as Promise<DeviceData[]>
  },
}
