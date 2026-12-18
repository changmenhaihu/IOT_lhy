package org.lhy.iotplatform.dto.security;

import java.time.LocalDateTime;
import java.util.List;

public record UserResponse(
        Long id,
        String username,
        String nickname,
        String email,
        Integer status,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<Long> roleIds) {
}
