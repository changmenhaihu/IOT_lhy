export interface UserResponse {
  id: number
  username: string
  nickname: string | null
  email: string | null
  status: number | null
  createdAt: string | null
  updatedAt: string | null
  roleIds: number[]
}

export interface UserCreateRequest {
  username: string
  password: string
  nickname?: string | null
  email?: string | null
}

export interface UserUpdateRequest {
  nickname?: string | null
  email?: string | null
  status?: number | null
}

export interface SysRole {
  id: number
  roleName: string
  roleKey: string
}

export interface RoleRequest {
  roleName: string
  roleKey: string
}

export interface SysPermission {
  id: number
  permKey: string
  permName: string
  status: number | null
  createdAt: string | null
  updatedAt: string | null
}

export interface PermissionRequest {
  permKey: string
  permName: string
  status?: number | null
}

export interface AuditLogResponse {
  id: number
  logId: string | null
  userId: number | null
  userName: string | null
  module: string | null
  action: string | null
  requestUrl: string | null
  requestMethod: string | null
  ip: string | null
  requestParams: string | null
  responseResult: string | null
  isSuccess: number | null
  errorMsg: string | null
  costTime: number | null
  createTime: string | null
}
