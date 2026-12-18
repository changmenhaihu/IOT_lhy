package org.lhy.iotplatform.security;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.mapper.SysUserMapper;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Component
@RequiredArgsConstructor
public class TokenService {

    private static final String TOKEN_PREFIX = "token:";
    private static final String USER_TOKENS_PREFIX = "user:tokens:";
    private static final String PERM_PREFIX = "perm:user:";
    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final SysUserMapper sysUserMapper;
    private final SecurityProperties securityProperties;

    public IssuedToken issueToken(Long userId, String username, String nickname) {
        String token = UUID.randomUUID().toString().replace("-", "");
        TokenData tokenData = new TokenData(userId, username, nickname);
        Duration tokenTtl = Duration.ofSeconds(securityProperties.getTokenTtlSeconds());
        redisTemplate.opsForValue().set(TOKEN_PREFIX + token, writeJson(tokenData), tokenTtl);
        String userTokensKey = USER_TOKENS_PREFIX + userId;
        redisTemplate.opsForSet().add(userTokensKey, token);
        redisTemplate.expire(userTokensKey, tokenTtl);
        return new IssuedToken(token, securityProperties.getTokenTtlSeconds());
    }

    public TokenData getTokenData(String token) {
        if (token == null || token.isBlank()) {
            return null;
        }
        String key = TOKEN_PREFIX + token;
        String json = redisTemplate.opsForValue().get(key);
        if (json == null) {
            return null;
        }
        TokenData tokenData = parseTokenData(json);
        if (tokenData == null) {
            redisTemplate.delete(key);
            return null;
        }
        Duration tokenTtl = Duration.ofSeconds(securityProperties.getTokenTtlSeconds());
        redisTemplate.expire(key, tokenTtl);
        if (tokenData.getUserId() != null) {
            redisTemplate.expire(USER_TOKENS_PREFIX + tokenData.getUserId(), tokenTtl);
        }
        return tokenData;
    }

    public void removeToken(String token) {
        if (token == null || token.isBlank()) {
            return;
        }
        String key = TOKEN_PREFIX + token;
        String json = redisTemplate.opsForValue().get(key);
        if (json != null) {
            TokenData tokenData = parseTokenData(json);
            if (tokenData != null && tokenData.getUserId() != null) {
                redisTemplate.opsForSet().remove(USER_TOKENS_PREFIX + tokenData.getUserId(), token);
            }
        }
        redisTemplate.delete(key);
    }

    public void kickOutAll(Long userId) {
        if (userId == null) {
            return;
        }
        String userTokensKey = USER_TOKENS_PREFIX + userId;
        Set<String> tokens = redisTemplate.opsForSet().members(userTokensKey);
        if (tokens != null) {
            for (String token : tokens) {
                redisTemplate.delete(TOKEN_PREFIX + token);
            }
        }
        redisTemplate.delete(userTokensKey);
        evictPermCache(userId);
    }

    public List<String> getPermKeys(Long userId) {
        String cacheKey = PERM_PREFIX + userId;
        String cached = redisTemplate.opsForValue().get(cacheKey);
        if (cached != null) {
            List<String> cachedPerms = parsePermList(cached);
            if (cachedPerms != null) {
                return cachedPerms;
            }
            redisTemplate.delete(cacheKey);
        }
        List<String> perms = sysUserMapper.selectPermKeysByUserId(userId);
        if (perms == null) {
            perms = List.of();
        }
        redisTemplate.opsForValue().set(cacheKey, writeJson(perms),
                Duration.ofSeconds(securityProperties.getPermCacheTtlSeconds()));
        return perms;
    }

    public void evictPermCache(Long userId) {
        if (userId == null) {
            return;
        }
        redisTemplate.delete(PERM_PREFIX + userId);
    }

    public void evictPermCaches(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        for (Long userId : userIds) {
            evictPermCache(userId);
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Redis 数据序列化失败", e);
        }
    }

    private TokenData parseTokenData(String json) {
        try {
            return objectMapper.readValue(json, TokenData.class);
        } catch (JsonProcessingException e) {
            log.warn("Token 数据解析失败: {}", e.getOriginalMessage());
            return null;
        }
    }

    private List<String> parsePermList(String json) {
        try {
            return objectMapper.readValue(json, STRING_LIST);
        } catch (JsonProcessingException e) {
            log.warn("权限缓存解析失败: {}", e.getOriginalMessage());
            return null;
        }
    }

    public record IssuedToken(String token, long expiresInSeconds) {
    }
}
