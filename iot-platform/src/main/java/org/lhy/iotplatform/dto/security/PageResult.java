package org.lhy.iotplatform.dto.security;

import java.util.List;

public record PageResult<T>(
        List<T> records,
        long total,
        long page,
        long size) {
}
