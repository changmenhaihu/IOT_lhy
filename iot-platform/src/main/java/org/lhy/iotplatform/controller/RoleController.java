package org.lhy.iotplatform.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.annotation.OperateLog;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.audit.AuditModule;
import org.lhy.iotplatform.dto.security.AssignPermissionsRequest;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.dto.security.RoleRequest;
import org.lhy.iotplatform.entity.SysRole;
import org.lhy.iotplatform.service.RbacAdminService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/roles")
@RequiredArgsConstructor
public class RoleController {

    private final RbacAdminService rbacAdminService;

    @GetMapping
    @RequirePerm("role:view")
    public PageResult<SysRole> list(@RequestParam(defaultValue = "1") long page,
                                    @RequestParam(defaultValue = "20") long size) {
        return rbacAdminService.pageRoles(PageRequest.of(page, size));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePerm("role:add")
    @OperateLog(module = AuditModule.ROLE, action = "创建角色")
    public SysRole create(@Valid @RequestBody RoleRequest request) {
        return rbacAdminService.createRole(request);
    }

    @PutMapping("/{roleId}")
    @RequirePerm("role:update")
    @OperateLog(module = AuditModule.ROLE, action = "修改角色")
    public SysRole update(@PathVariable Long roleId, @Valid @RequestBody RoleRequest request) {
        return rbacAdminService.updateRole(roleId, request);
    }

    @DeleteMapping("/{roleId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm("role:delete")
    @OperateLog(module = AuditModule.ROLE, action = "删除角色")
    public void delete(@PathVariable Long roleId) {
        rbacAdminService.deleteRole(roleId);
    }

    @PutMapping("/{roleId}/permissions")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm("role:assignPerm")
    @OperateLog(module = AuditModule.ROLE, action = "分配角色权限")
    public void assignPermissions(@PathVariable Long roleId,
                                  @Valid @RequestBody AssignPermissionsRequest request) {
        rbacAdminService.assignPermissions(roleId, request.permIds());
    }
}
