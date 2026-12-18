package org.lhy.iotplatform.dto.security;

public record AuditLogQuery(
        long page,
        long size,
        Long userId,
        String module,
        Integer isSuccess) {
}
