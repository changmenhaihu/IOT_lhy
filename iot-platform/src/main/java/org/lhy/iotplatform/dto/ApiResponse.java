package org.lhy.iotplatform.dto;

import java.time.Instant;

/**
 * 统一成功响应信封。
 * <p>
 * code = 0 表示成功；失败响应沿用 {@link ApiError}（其 code 非 0）。
 * 客户端可用 code 是否为 0 快速判断结果，再按 data / error 字段解析正文。
 *
 * @param <T> 业务数据类型
 */
public record ApiResponse<T>(
        int code,
        String message,
        T data,
        Instant timestamp
) {
    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(0, "ok", data, Instant.now());
    }
}
