package org.lhy.iotplatform.dto.security;

import java.time.LocalDateTime;

public record AuditLogResponse(
        Long id,
        String logId,
        Long userId,
        String userName,
        String module,
        String action,
        String requestUrl,
        String requestMethod,
        String ip,
        String requestParams,
        String responseResult,
        Integer isSuccess,
        String errorMsg,
        Long costTime,
        LocalDateTime createTime) {
}
