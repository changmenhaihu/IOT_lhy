package org.lhy.iotplatform.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.annotation.OperateLog;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.audit.AuditModule;
import org.lhy.iotplatform.dto.security.AssignRolesRequest;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.dto.security.UserCreateRequest;
import org.lhy.iotplatform.dto.security.UserResponse;
import org.lhy.iotplatform.dto.security.UserUpdateRequest;
import org.lhy.iotplatform.security.AuthAttributes;
import org.lhy.iotplatform.service.RbacAdminService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserAdminController {

    private final RbacAdminService rbacAdminService;

    @GetMapping
    @RequirePerm("user:view")
    public PageResult<UserResponse> list(@RequestParam(defaultValue = "1") long page,
                                         @RequestParam(defaultValue = "20") long size) {
        return rbacAdminService.pageUsers(PageRequest.of(page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePerm("user:add")
    @OperateLog(module = AuditModule.USER, action = "创建用户")
    public UserResponse create(@Valid @RequestBody UserCreateRequest request) {
        return rbacAdminService.createUser(request);
    }

    @PutMapping("/{userId}")
    @RequirePerm("user:update")
    @OperateLog(module = AuditModule.USER, action = "修改用户")
    public UserResponse update(@PathVariable Long userId,
                               @Valid @RequestBody UserUpdateRequest request) {
        return rbacAdminService.updateUser(userId, request);
    }

    @DeleteMapping("/{userId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm("user:delete")
    @OperateLog(module = AuditModule.USER, action = "删除用户")
    public void delete(@PathVariable Long userId,
                       @RequestAttribute(AuthAttributes.USER_ID) Long currentUserId) {
        rbacAdminService.deleteUser(userId, currentUserId);
    }

    @PutMapping("/{userId}/roles")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm("user:assignRole")
    @OperateLog(module = AuditModule.USER, action = "分配用户角色")
    public void assignRoles(@PathVariable Long userId,
                            @Valid @RequestBody AssignRolesRequest request) {
        rbacAdminService.assignRoles(userId, request.roleIds());
    }
}
