package org.lhy.iotplatform.controller;

import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.dto.security.AuditLogQuery;
import org.lhy.iotplatform.dto.security.AuditLogResponse;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.service.AuditLogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit/logs")
@RequiredArgsConstructor
public class AuditLogController {

    private final AuditLogService auditLogService;

    @GetMapping
    @RequirePerm("log:view")
    public PageResult<AuditLogResponse> page(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) Long userId,
            @RequestParam(required = false) String module,
            @RequestParam(required = false) Integer isSuccess) {
        return auditLogService.page(new AuditLogQuery(page, size, userId, module, isSuccess));
    }
}
