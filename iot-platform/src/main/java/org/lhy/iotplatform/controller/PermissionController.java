package org.lhy.iotplatform.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.annotation.OperateLog;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.audit.AuditModule;
import org.lhy.iotplatform.dto.security.PermissionRequest;
import org.lhy.iotplatform.entity.SysPermission;
import org.lhy.iotplatform.service.RbacAdminService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/permissions")
@RequiredArgsConstructor
public class PermissionController {

    private final RbacAdminService rbacAdminService;

    @GetMapping
    @RequirePerm("perm:view")
    public List<SysPermission> list() {
        return rbacAdminService.listPermissions();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @RequirePerm("perm:add")
    @OperateLog(module = AuditModule.PERMISSION, action = "创建权限")
    public SysPermission create(@Valid @RequestBody PermissionRequest request) {
        return rbacAdminService.createPermission(request);
    }

    @PutMapping("/{permId}")
    @RequirePerm("perm:update")
    @OperateLog(module = AuditModule.PERMISSION, action = "修改权限")
    public SysPermission update(@PathVariable Long permId,
                                @Valid @RequestBody PermissionRequest request) {
        return rbacAdminService.updatePermission(permId, request);
    }

    @DeleteMapping("/{permId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @RequirePerm("perm:delete")
    @OperateLog(module = AuditModule.PERMISSION, action = "删除权限")
    public void delete(@PathVariable Long permId) {
        rbacAdminService.deletePermission(permId);
    }
}
