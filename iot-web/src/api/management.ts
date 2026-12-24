import http from '@/utils/request'
import type { PageResult } from '@/types/api'
import type {
  CollectionTask,
  CollectionTaskRequest,
  Device,
  DeviceCreateRequest,
  DeviceData,
  DevicePoint,
  DevicePointCreateRequest,
  DevicePointUpdateRequest,
  DeviceStatusHistory,
  DeviceUpdateRequest,
  PointControlRequest,
  PointControlResponse,
} from '@/types/management'

export const managementApi = {
  listDevices(page = 1, size = 20): Promise<PageResult<Device>> {
    return http.get<PageResult<Device>>('/devices', { params: { page, size } }) as unknown as Promise<PageResult<Device>>
  },
  getDevice(deviceId: string): Promise<Device> {
    return http.get<Device>(`/devices/${encodeURIComponent(deviceId)}`) as unknown as Promise<Device>
  },
  createDevice(payload: DeviceCreateRequest): Promise<Device> {
    return http.post<Device>('/devices', payload) as unknown as Promise<Device>
  },
  updateDevice(deviceId: string, payload: DeviceUpdateRequest): Promise<Device> {
    return http.put<Device>(`/devices/${encodeURIComponent(deviceId)}`, payload) as unknown as Promise<Device>
  },
  deleteDevice(deviceId: string, cascade = false): Promise<void> {
    return http.delete(`/devices/${encodeURIComponent(deviceId)}`, {
      params: { cascade },
    }) as unknown as Promise<void>
  },
  listStatusHistory(deviceId: string, page = 1, size = 20): Promise<PageResult<DeviceStatusHistory>> {
    return http.get<PageResult<DeviceStatusHistory>>(`/devices/${encodeURIComponent(deviceId)}/status/history`, {
      params: { page, size },
    }) as unknown as Promise<PageResult<DeviceStatusHistory>>
  },
  listPoints(deviceId: string, page = 1, size = 20): Promise<PageResult<DevicePoint>> {
    return http.get<PageResult<DevicePoint>>(`/devices/${encodeURIComponent(deviceId)}/points`, {
      params: { page, size },
    }) as unknown as Promise<PageResult<DevicePoint>>
  },
  createPoint(deviceId: string, payload: DevicePointCreateRequest): Promise<DevicePoint> {
    return http.post<DevicePoint>(`/devices/${encodeURIComponent(deviceId)}/points`, payload) as unknown as Promise<DevicePoint>
  },
  updatePoint(deviceId: string, pointKey: string, payload: DevicePointUpdateRequest): Promise<DevicePoint> {
    return http.put<DevicePoint>(
      `/devices/${encodeURIComponent(deviceId)}/points/${encodeURIComponent(pointKey)}`,
      payload,
    ) as unknown as Promise<DevicePoint>
  },
  deletePoint(deviceId: string, pointKey: string): Promise<void> {
    return http.delete(
      `/devices/${encodeURIComponent(deviceId)}/points/${encodeURIComponent(pointKey)}`,
    ) as unknown as Promise<void>
  },
  listTasks(deviceId: string, page = 1, size = 20): Promise<PageResult<CollectionTask>> {
    return http.get<PageResult<CollectionTask>>(`/devices/${encodeURIComponent(deviceId)}/tasks`, {
      params: { page, size },
    }) as unknown as Promise<PageResult<CollectionTask>>
  },
  createTask(deviceId: string, payload: CollectionTaskRequest): Promise<CollectionTask> {
    return http.post<CollectionTask>(`/devices/${encodeURIComponent(deviceId)}/tasks`, payload) as unknown as Promise<CollectionTask>
  },
  updateTask(deviceId: string, taskId: number, payload: CollectionTaskRequest): Promise<CollectionTask> {
    return http.put<CollectionTask>(
      `/devices/${encodeURIComponent(deviceId)}/tasks/${taskId}`,
      payload,
    ) as unknown as Promise<CollectionTask>
  },
  deleteTask(deviceId: string, taskId: number): Promise<void> {
    return http.delete(`/devices/${encodeURIComponent(deviceId)}/tasks/${taskId}`) as unknown as Promise<void>
  },
  getDeviceData(deviceId: string, query: { pointKey?: string; limit?: number } = {}): Promise<DeviceData[]> {
    return http.get<DeviceData[]>(`/devices/${encodeURIComponent(deviceId)}/data`, {
      params: { limit: 100, ...query },
    }) as unknown as Promise<DeviceData[]>
  },
  sendCommand(deviceId: string, pointKey: string, payload: PointControlRequest): Promise<PointControlResponse> {
    return http.post<PointControlResponse>(
      `/devices/${encodeURIComponent(deviceId)}/points/${encodeURIComponent(pointKey)}/control`,
      payload,
    ) as unknown as Promise<PointControlResponse>
  },
}
