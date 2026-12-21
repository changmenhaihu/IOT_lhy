package org.lhy.iotplatform.service;

import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.dto.security.PermissionRequest;
import org.lhy.iotplatform.dto.security.RoleRequest;
import org.lhy.iotplatform.dto.security.UserCreateRequest;
import org.lhy.iotplatform.dto.security.UserResponse;
import org.lhy.iotplatform.dto.security.UserUpdateRequest;
import org.lhy.iotplatform.entity.SysPermission;
import org.lhy.iotplatform.entity.SysRole;

import java.util.List;

public interface RbacAdminService {

    List<UserResponse> listUsers();

    PageResult<UserResponse> pageUsers(PageRequest request);

    UserResponse createUser(UserCreateRequest request);

    UserResponse updateUser(Long userId, UserUpdateRequest request);

    void deleteUser(Long userId, Long currentUserId);

    void assignRoles(Long userId, List<Long> roleIds);

    List<SysRole> listRoles();

    PageResult<SysRole> pageRoles(PageRequest request);

    SysRole createRole(RoleRequest request);

    SysRole updateRole(Long roleId, RoleRequest request);

    void deleteRole(Long roleId);

    void assignPermissions(Long roleId, List<Long> permIds);

    List<SysPermission> listPermissions();

    PageResult<SysPermission> pagePermissions(PageRequest request);

    SysPermission createPermission(PermissionRequest request);

    SysPermission updatePermission(Long permId, PermissionRequest request);

    void deletePermission(Long permId);
}
