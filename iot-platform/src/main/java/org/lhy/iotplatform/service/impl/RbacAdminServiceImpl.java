package org.lhy.iotplatform.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.convert.UserConvert;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.dto.security.PermissionRequest;
import org.lhy.iotplatform.dto.security.RoleRequest;
import org.lhy.iotplatform.dto.security.UserCreateRequest;
import org.lhy.iotplatform.dto.security.UserResponse;
import org.lhy.iotplatform.dto.security.UserUpdateRequest;
import org.lhy.iotplatform.entity.SysPermission;
import org.lhy.iotplatform.entity.SysRole;
import org.lhy.iotplatform.entity.SysRolePermission;
import org.lhy.iotplatform.entity.SysUser;
import org.lhy.iotplatform.entity.SysUserRole;
import org.lhy.iotplatform.exception.ApiException;
import org.lhy.iotplatform.mapper.SysPermissionMapper;
import org.lhy.iotplatform.mapper.SysRoleMapper;
import org.lhy.iotplatform.mapper.SysRolePermissionMapper;
import org.lhy.iotplatform.mapper.SysUserMapper;
import org.lhy.iotplatform.mapper.SysUserRoleMapper;
import org.lhy.iotplatform.security.TokenService;
import org.lhy.iotplatform.service.RbacAdminService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RbacAdminServiceImpl implements RbacAdminService {

    private static final String BUILT_IN_ADMIN_ROLE_KEY = "admin";

    private final SysUserMapper sysUserMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SysPermissionMapper sysPermissionMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysRolePermissionMapper sysRolePermissionMapper;
    private final PasswordEncoder passwordEncoder;
    private final TokenService tokenService;
    private final UserConvert userConvert;

    @Override
    public List<UserResponse> listUsers() {
        List<SysUser> users = sysUserMapper.selectList(
                new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getId));
        Map<Long, List<Long>> rolesByUser = sysUserRoleMapper.selectList(null).stream()
                .collect(Collectors.groupingBy(SysUserRole::getUserId,
                        Collectors.mapping(SysUserRole::getRoleId, Collectors.toList())));
        return users.stream()
                .map(user -> userConvert.toResponse(user,
                        rolesByUser.getOrDefault(user.getId(), List.of())))
                .toList();
    }

    @Override
    public PageResult<UserResponse> pageUsers(PageRequest request) {
        Page<SysUser> page = sysUserMapper.selectPage(
                new Page<>(request.page(), request.size()),
                new LambdaQueryWrapper<SysUser>().orderByAsc(SysUser::getId));
        List<SysUser> users = page.getRecords();
        Map<Long, List<Long>> rolesByUser;
        if (users.isEmpty()) {
            rolesByUser = Map.of();
        } else {
            List<Long> userIds = users.stream().map(SysUser::getId).toList();
            rolesByUser = sysUserRoleMapper.selectList(
                            new LambdaQueryWrapper<SysUserRole>().in(SysUserRole::getUserId, userIds))
                    .stream()
                    .collect(Collectors.groupingBy(SysUserRole::getUserId,
                            Collectors.mapping(SysUserRole::getRoleId, Collectors.toList())));
        }
        List<UserResponse> records = users.stream()
                .map(user -> userConvert.toResponse(user,
                        rolesByUser.getOrDefault(user.getId(), List.of())))
                .toList();
        return new PageResult<>(records, page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserResponse createUser(UserCreateRequest request) {
        String username = request.username().trim();
        if (sysUserMapper.selectCount(
                new LambdaQueryWrapper<SysUser>().eq(SysUser::getUsername, username)) > 0) {
            throw ApiException.conflict("用户名已存在: " + username);
        }
        SysUser user = new SysUser();
        user.setUsername(username);
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setNickname(normalizeBlank(request.nickname()));
        user.setEmail(normalizeBlank(request.email()));
        user.setStatus(1);
        try {
            sysUserMapper.insert(user);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("用户名已存在: " + username);
        }
        return userConvert.toResponse(requireUser(user.getId()), List.of());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserResponse updateUser(Long userId, UserUpdateRequest request) {
        SysUser user = requireUser(userId);
        if (request.nickname() != null) {
            user.setNickname(normalizeBlank(request.nickname()));
        }
        if (request.email() != null) {
            user.setEmail(normalizeBlank(request.email()));
        }
        if (request.status() != null) {
            user.setStatus(request.status());
        }
        user.setCreatedAt(null);
        user.setUpdatedAt(null);
        sysUserMapper.updateById(user);
        if (Integer.valueOf(0).equals(user.getStatus())) {
            tokenService.kickOutAll(userId);
        }
        return userConvert.toResponse(requireUser(userId), roleIdsOfUser(userId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteUser(Long userId, Long currentUserId) {
        if (userId.equals(currentUserId)) {
            throw ApiException.badRequest("不能删除当前登录用户");
        }
        requireUser(userId);
        sysUserRoleMapper.delete(
                new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, userId));
        sysUserMapper.deleteById(userId);
        tokenService.kickOutAll(userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignRoles(Long userId, List<Long> roleIds) {
        requireUser(userId);
        List<Long> distinctRoleIds = roleIds.stream().distinct().toList();
        ensureRolesExist(distinctRoleIds);
        sysUserRoleMapper.delete(
                new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, userId));
        for (Long roleId : distinctRoleIds) {
            SysUserRole userRole = new SysUserRole();
            userRole.setUserId(userId);
            userRole.setRoleId(roleId);
            sysUserRoleMapper.insert(userRole);
        }
        tokenService.evictPermCache(userId);
    }

    @Override
    public List<SysRole> listRoles() {
        return sysRoleMapper.selectList(new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getId));
    }

    @Override
    public PageResult<SysRole> pageRoles(PageRequest request) {
        Page<SysRole> page = sysRoleMapper.selectPage(
                new Page<>(request.page(), request.size()),
                new LambdaQueryWrapper<SysRole>().orderByAsc(SysRole::getId));
        return new PageResult<>(page.getRecords(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysRole createRole(RoleRequest request) {
        String roleName = request.roleName().trim();
        String roleKey = request.roleKey().trim();
        if (sysRoleMapper.selectCount(
                new LambdaQueryWrapper<SysRole>().eq(SysRole::getRoleKey, roleKey)) > 0) {
            throw ApiException.conflict("角色标识已存在: " + roleKey);
        }
        if (sysRoleMapper.selectCount(
                new LambdaQueryWrapper<SysRole>().eq(SysRole::getRoleName, roleName)) > 0) {
            throw ApiException.conflict("角色名称已存在: " + roleName);
        }
        SysRole role = new SysRole();
        role.setRoleName(roleName);
        role.setRoleKey(roleKey);
        try {
            sysRoleMapper.insert(role);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("角色标识已存在: " + roleKey);
        }
        return requireRole(role.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysRole updateRole(Long roleId, RoleRequest request) {
        SysRole role = requireRole(roleId);
        String roleName = request.roleName().trim();
        String roleKey = request.roleKey().trim();
        if (sysRoleMapper.selectCount(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getRoleKey, roleKey).ne(SysRole::getId, roleId)) > 0) {
            throw ApiException.conflict("角色标识已存在: " + roleKey);
        }
        if (sysRoleMapper.selectCount(new LambdaQueryWrapper<SysRole>()
                .eq(SysRole::getRoleName, roleName).ne(SysRole::getId, roleId)) > 0) {
            throw ApiException.conflict("角色名称已存在: " + roleName);
        }
        if (BUILT_IN_ADMIN_ROLE_KEY.equals(role.getRoleKey())
                && !BUILT_IN_ADMIN_ROLE_KEY.equals(roleKey)) {
            throw ApiException.badRequest("内置管理员角色的标识不可修改");
        }
        role.setRoleName(roleName);
        role.setRoleKey(roleKey);
        sysRoleMapper.updateById(role);
        return requireRole(roleId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteRole(Long roleId) {
        SysRole role = requireRole(roleId);
        if (BUILT_IN_ADMIN_ROLE_KEY.equals(role.getRoleKey())) {
            throw ApiException.badRequest("内置管理员角色不可删除");
        }
        List<Long> affectedUserIds = userIdsOfRole(roleId);
        sysRolePermissionMapper.delete(
                new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getRoleId, roleId));
        sysUserRoleMapper.delete(
                new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getRoleId, roleId));
        sysRoleMapper.deleteById(roleId);
        tokenService.evictPermCaches(affectedUserIds);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignPermissions(Long roleId, List<Long> permIds) {
        requireRole(roleId);
        List<Long> distinctPermIds = permIds.stream().distinct().toList();
        ensurePermissionsExist(distinctPermIds);
        sysRolePermissionMapper.delete(
                new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getRoleId, roleId));
        for (Long permId : distinctPermIds) {
            SysRolePermission rolePermission = new SysRolePermission();
            rolePermission.setRoleId(roleId);
            rolePermission.setPermId(permId);
            sysRolePermissionMapper.insert(rolePermission);
        }
        tokenService.evictPermCaches(userIdsOfRole(roleId));
    }

    @Override
    public List<SysPermission> listPermissions() {
        return sysPermissionMapper.selectList(
                new LambdaQueryWrapper<SysPermission>().orderByAsc(SysPermission::getId));
    }

    @Override
    public PageResult<SysPermission> pagePermissions(PageRequest request) {
        Page<SysPermission> page = sysPermissionMapper.selectPage(
                new Page<>(request.page(), request.size()),
                new LambdaQueryWrapper<SysPermission>().orderByAsc(SysPermission::getId));
        return new PageResult<>(page.getRecords(), page.getTotal(), page.getCurrent(), page.getSize());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysPermission createPermission(PermissionRequest request) {
        String permKey = request.permKey().trim();
        String permName = request.permName().trim();
        if (sysPermissionMapper.selectCount(
                new LambdaQueryWrapper<SysPermission>().eq(SysPermission::getPermKey, permKey)) > 0) {
            throw ApiException.conflict("权限标识已存在: " + permKey);
        }
        SysPermission permission = new SysPermission();
        permission.setPermKey(permKey);
        permission.setPermName(permName);
        permission.setStatus(request.status() != null ? request.status() : 1);
        try {
            sysPermissionMapper.insert(permission);
        } catch (DuplicateKeyException e) {
            throw ApiException.conflict("权限标识已存在: " + permKey);
        }
        return requirePermission(permission.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public SysPermission updatePermission(Long permId, PermissionRequest request) {
        SysPermission permission = requirePermission(permId);
        String permKey = request.permKey().trim();
        String permName = request.permName().trim();
        if (sysPermissionMapper.selectCount(new LambdaQueryWrapper<SysPermission>()
                .eq(SysPermission::getPermKey, permKey).ne(SysPermission::getId, permId)) > 0) {
            throw ApiException.conflict("权限标识已存在: " + permKey);
        }
        boolean authorizationChanged = !permKey.equals(permission.getPermKey());
        if (request.status() != null && !request.status().equals(permission.getStatus())) {
            permission.setStatus(request.status());
            authorizationChanged = true;
        }
        permission.setPermKey(permKey);
        permission.setPermName(permName);
        permission.setCreatedAt(null);
        permission.setUpdatedAt(null);
        sysPermissionMapper.updateById(permission);
        if (authorizationChanged) {
            evictUsersOfRoles(roleIdsOfPermission(permId));
        }
        return requirePermission(permId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deletePermission(Long permId) {
        requirePermission(permId);
        List<Long> affectedRoleIds = roleIdsOfPermission(permId);
        sysRolePermissionMapper.delete(
                new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getPermId, permId));
        sysPermissionMapper.deleteById(permId);
        evictUsersOfRoles(affectedRoleIds);
    }

    private SysUser requireUser(Long userId) {
        SysUser user = sysUserMapper.selectById(userId);
        if (user == null) {
            throw ApiException.notFound("用户不存在: " + userId);
        }
        return user;
    }

    private SysRole requireRole(Long roleId) {
        SysRole role = sysRoleMapper.selectById(roleId);
        if (role == null) {
            throw ApiException.notFound("角色不存在: " + roleId);
        }
        return role;
    }

    private SysPermission requirePermission(Long permId) {
        SysPermission permission = sysPermissionMapper.selectById(permId);
        if (permission == null) {
            throw ApiException.notFound("权限不存在: " + permId);
        }
        return permission;
    }

    private List<Long> roleIdsOfUser(Long userId) {
        return sysUserRoleMapper.selectList(
                        new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getUserId, userId))
                .stream().map(SysUserRole::getRoleId).toList();
    }

    private List<Long> userIdsOfRole(Long roleId) {
        return sysUserRoleMapper.selectList(
                        new LambdaQueryWrapper<SysUserRole>().eq(SysUserRole::getRoleId, roleId))
                .stream().map(SysUserRole::getUserId).distinct().toList();
    }

    private List<Long> roleIdsOfPermission(Long permId) {
        return sysRolePermissionMapper.selectList(
                        new LambdaQueryWrapper<SysRolePermission>().eq(SysRolePermission::getPermId, permId))
                .stream().map(SysRolePermission::getRoleId).distinct().toList();
    }

    private void ensureRolesExist(Collection<Long> roleIds) {
        if (roleIds.isEmpty()) {
            return;
        }
        Set<Long> existing = sysRoleMapper.selectList(
                        new LambdaQueryWrapper<SysRole>().in(SysRole::getId, roleIds))
                .stream().map(SysRole::getId).collect(Collectors.toSet());
        List<Long> missing = roleIds.stream().filter(id -> !existing.contains(id)).toList();
        if (!missing.isEmpty()) {
            throw ApiException.badRequest("角色不存在: " + missing);
        }
    }

    private void ensurePermissionsExist(Collection<Long> permIds) {
        if (permIds.isEmpty()) {
            return;
        }
        Set<Long> existing = sysPermissionMapper.selectList(
                        new LambdaQueryWrapper<SysPermission>().in(SysPermission::getId, permIds))
                .stream().map(SysPermission::getId).collect(Collectors.toSet());
        List<Long> missing = permIds.stream().filter(id -> !existing.contains(id)).toList();
        if (!missing.isEmpty()) {
            throw ApiException.badRequest("权限不存在: " + missing);
        }
    }

    private void evictUsersOfRoles(Collection<Long> roleIds) {
        if (roleIds.isEmpty()) {
            return;
        }
        List<Long> userIds = sysUserRoleMapper.selectList(
                        new LambdaQueryWrapper<SysUserRole>().in(SysUserRole::getRoleId, roleIds))
                .stream().map(SysUserRole::getUserId).distinct().toList();
        tokenService.evictPermCaches(userIds);
    }

    private String normalizeBlank(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
