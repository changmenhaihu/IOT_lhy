import http from '@/utils/request'
import type { PageResult } from '@/types/api'
import type {
  AuditLogResponse,
  PermissionRequest,
  RoleRequest,
  SysPermission,
  SysRole,
  UserCreateRequest,
  UserResponse,
  UserUpdateRequest,
} from '@/types/system'

export interface AuditLogQuery {
  page?: number
  size?: number
  userId?: number
  module?: string
  isSuccess?: number
}

export const systemApi = {
  listUsers(page = 1, size = 20): Promise<PageResult<UserResponse>> {
    return http.get<PageResult<UserResponse>>('/users', { params: { page, size } }) as unknown as Promise<PageResult<UserResponse>>
  },
  createUser(payload: UserCreateRequest): Promise<UserResponse> {
    return http.post<UserResponse>('/users', payload) as unknown as Promise<UserResponse>
  },
  updateUser(userId: number, payload: UserUpdateRequest): Promise<UserResponse> {
    return http.put<UserResponse>(`/users/${userId}`, payload) as unknown as Promise<UserResponse>
  },
  deleteUser(userId: number): Promise<void> {
    return http.delete(`/users/${userId}`) as unknown as Promise<void>
  },
  assignRoles(userId: number, roleIds: number[]): Promise<void> {
    return http.put(`/users/${userId}/roles`, { roleIds }) as unknown as Promise<void>
  },
  listRoles(page = 1, size = 100): Promise<PageResult<SysRole>> {
    return http.get<PageResult<SysRole>>('/roles', { params: { page, size } }) as unknown as Promise<PageResult<SysRole>>
  },
  createRole(payload: RoleRequest): Promise<SysRole> {
    return http.post<SysRole>('/roles', payload) as unknown as Promise<SysRole>
  },
  updateRole(roleId: number, payload: RoleRequest): Promise<SysRole> {
    return http.put<SysRole>(`/roles/${roleId}`, payload) as unknown as Promise<SysRole>
  },
  deleteRole(roleId: number): Promise<void> {
    return http.delete(`/roles/${roleId}`) as unknown as Promise<void>
  },
  assignPermissions(roleId: number, permIds: number[]): Promise<void> {
    return http.put(`/roles/${roleId}/permissions`, { permIds }) as unknown as Promise<void>
  },
  listPermissions(page = 1, size = 100): Promise<PageResult<SysPermission>> {
    return http.get<PageResult<SysPermission>>('/permissions', { params: { page, size } }) as unknown as Promise<PageResult<SysPermission>>
  },
  createPermission(payload: PermissionRequest): Promise<SysPermission> {
    return http.post<SysPermission>('/permissions', payload) as unknown as Promise<SysPermission>
  },
  updatePermission(permId: number, payload: PermissionRequest): Promise<SysPermission> {
    return http.put<SysPermission>(`/permissions/${permId}`, payload) as unknown as Promise<SysPermission>
  },
  deletePermission(permId: number): Promise<void> {
    return http.delete(`/permissions/${permId}`) as unknown as Promise<void>
  },
  listAuditLogs(query: AuditLogQuery = {}): Promise<PageResult<AuditLogResponse>> {
    return http.get<PageResult<AuditLogResponse>>('/audit/logs', {
      params: { page: 1, size: 20, ...query },
    }) as unknown as Promise<PageResult<AuditLogResponse>>
  },
}
