package org.lhy.iotplatform.dto.security;

public record LoginResponse(
        String token,
        String tokenType,
        long expiresInSeconds,
        Long userId,
        String username,
        String nickname) {
}
