export interface ApiResponse<T> {
  code: number
  message: string
  data: T
  timestamp: string
}

export interface ApiError {
  timestamp: string
  code: number
  status: number
  error: string
  message: string
  path: string
}

export interface PageResult<T> {
  records: T[]
  total: number
  page: number
  size: number
}

export interface LoginRequest {
  username: string
  password: string
}

export interface LoginResponse {
  token: string
  tokenType: string
  expiresInSeconds: number
  userId: number
  username: string
  nickname: string | null
}

export interface CurrentUserResponse {
  userId: number
  username: string
  nickname: string | null
  email: string | null
  permList: string[]
}

export interface ChangePasswordRequest {
  oldPassword: string
  newPassword: string
  confirmPassword: string
}
