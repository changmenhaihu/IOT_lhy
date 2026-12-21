package org.lhy.iotplatform.dto;

import java.time.Instant;

/**
 * 统一错误响应体，与 {@link ApiResponse} 的成功信封共用 code 字段：
 * 成功 code=0，失败 code 非 0（通常取 HTTP 状态码）。
 */
public record ApiError(
        Instant timestamp,
        int code,
        int status,
        String error,
        String message,
        String path
) {
    /** 兼容旧调用：code 默认取 HTTP 状态码。 */
    public ApiError(Instant timestamp, int status, String error, String message, String path) {
        this(timestamp, status, status, error, message, path);
    }
}
