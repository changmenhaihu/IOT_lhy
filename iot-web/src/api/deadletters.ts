import http from '@/utils/request'
import type { PageResult } from '@/types/api'
import type { DeadLetterResponse } from '@/types/dashboard'
import type {
  DeadLetterBatchReplayRequest,
  DeadLetterBatchReplayResponse,
  DeadLetterReplayResponse,
} from '@/types/management'

export interface DeadLetterQuery {
  page?: number
  size?: number
  deviceId?: string
  errorType?: string
  status?: string
}

export const deadLettersApi = {
  list(query: DeadLetterQuery = {}): Promise<PageResult<DeadLetterResponse>> {
    return http.get<PageResult<DeadLetterResponse>>('/dead-letters', {
      params: { page: 1, size: 20, ...query },
    }) as unknown as Promise<PageResult<DeadLetterResponse>>
  },
  replay(id: number): Promise<DeadLetterReplayResponse> {
    return http.post<DeadLetterReplayResponse>(`/dead-letters/${id}/replay`) as unknown as Promise<DeadLetterReplayResponse>
  },
  replayBatch(payload?: DeadLetterBatchReplayRequest): Promise<DeadLetterBatchReplayResponse> {
    return http.post<DeadLetterBatchReplayResponse>('/dead-letters/replay', payload ?? {}) as unknown as Promise<DeadLetterBatchReplayResponse>
  },
  abandon(id: number, reason?: string): Promise<DeadLetterResponse> {
    return http.post<DeadLetterResponse>(`/dead-letters/${id}/abandon`, null, {
      params: reason ? { reason } : {},
    }) as unknown as Promise<DeadLetterResponse>
  },
}
