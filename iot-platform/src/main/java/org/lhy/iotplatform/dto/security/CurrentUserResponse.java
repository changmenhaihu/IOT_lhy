package org.lhy.iotplatform.dto.security;

import java.util.List;

public record CurrentUserResponse(
        Long userId,
        String username,
        String nickname,
        String email,
        List<String> permList) {
}
