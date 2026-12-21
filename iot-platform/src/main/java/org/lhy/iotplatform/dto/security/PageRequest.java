package org.lhy.iotplatform.dto.security;

/**
 * 统一分页请求参数：page 从 1 起，size 上限 100。
 * 与审计日志分页（AuditLogQuery）保持一致的边界约束。
 */
public record PageRequest(long page, long size) {

    public static final long DEFAULT_PAGE = 1;
    public static final long DEFAULT_SIZE = 20;
    public static final long MAX_SIZE = 100;

    public PageRequest {
        page = Math.max(page, 1);
        size = Math.min(Math.max(size, 1), MAX_SIZE);
    }

    public static PageRequest of(long page, long size) {
        return new PageRequest(page, size);
    }
}
