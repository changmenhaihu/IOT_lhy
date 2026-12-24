import http from '@/utils/request'
import type { PageResult } from '@/types/api'
import type { CommandStatusResponse } from '@/types/dashboard'
import type { PointControlResponse } from '@/types/management'

export interface CommandQuery {
  page?: number
  size?: number
  deviceId?: string
  status?: string
}

export const commandsApi = {
  list(query: CommandQuery = {}): Promise<PageResult<CommandStatusResponse>> {
    return http.get<PageResult<CommandStatusResponse>>('/commands', {
      params: { page: 1, size: 20, ...query },
    }) as unknown as Promise<PageResult<CommandStatusResponse>>
  },
  get(commandId: string): Promise<CommandStatusResponse> {
    return http.get<CommandStatusResponse>(`/commands/${encodeURIComponent(commandId)}`) as unknown as Promise<CommandStatusResponse>
  },
  cancel(commandId: string): Promise<CommandStatusResponse> {
    return http.post<CommandStatusResponse>(`/commands/${encodeURIComponent(commandId)}/cancel`) as unknown as Promise<CommandStatusResponse>
  },
  retry(commandId: string): Promise<PointControlResponse> {
    return http.post<PointControlResponse>(`/commands/${encodeURIComponent(commandId)}/retry`) as unknown as Promise<PointControlResponse>
  },
}
