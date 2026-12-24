import http from '@/utils/request'
import type { ChangePasswordRequest, CurrentUserResponse, LoginRequest, LoginResponse } from '@/types/api'

export const authApi = {
  login(payload: LoginRequest): Promise<LoginResponse> {
    return http.post<LoginResponse>('/auth/login', payload) as unknown as Promise<LoginResponse>
  },
  me(): Promise<CurrentUserResponse> {
    return http.get<CurrentUserResponse>('/auth/me') as unknown as Promise<CurrentUserResponse>
  },
  logout(): Promise<void> {
    return http.post('/auth/logout') as unknown as Promise<void>
  },
  changePassword(payload: ChangePasswordRequest): Promise<void> {
    return http.post('/auth/changePassword', payload) as unknown as Promise<void>
  },
}
