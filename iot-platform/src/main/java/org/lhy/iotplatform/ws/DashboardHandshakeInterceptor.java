package org.lhy.iotplatform.ws;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.WebSocketProperties;
import org.lhy.iotplatform.security.AuthAttributes;
import org.lhy.iotplatform.security.TokenData;
import org.lhy.iotplatform.security.TokenService;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 握手期鉴权：query 参数 token 优先校验，缺省则放行建连并交由首帧 auth 完成认证。
 * <p>浏览器原生 WebSocket 无法自定义请求头，故 token 走 query；对 URL 落日志敏感的场景
 * 可改用首帧 {@code {"type":"auth","token":"..."}}，两种方式等价。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DashboardHandshakeInterceptor implements HandshakeInterceptor {

    public static final String ATTR_ALLOWED_TOPICS = "iot.ws.allowedTopics";
    public static final String ATTR_PENDING_AUTH = "iot.ws.pendingAuth";
    public static final String TOKEN_PARAM = "token";

    private final TokenService tokenService;
    private final WebSocketProperties properties;
    private final DashboardSessionRegistry registry;

    @Override
    public boolean beforeHandshake(ServerHttpRequest request, ServerHttpResponse response,
                                   WebSocketHandler wsHandler, Map<String, Object> attributes) {
        if (registry.isFull()) {
            log.warn("看板会话数已达上限 {}，拒绝握手", properties.getMaxSessions());
            response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
            return false;
        }
        String token = extractToken(request);
        if (token == null || token.isBlank()) {
            attributes.put(ATTR_PENDING_AUTH, Boolean.TRUE);
            return true;
        }
        try {
            TokenData tokenData = tokenService.getTokenData(token);
            if (tokenData == null) {
                response.setStatusCode(HttpStatus.UNAUTHORIZED);
                return false;
            }
            Set<DashboardTopic> allowed = allowedTopics(tokenService.getPermKeys(tokenData.getUserId()));
            if (allowed.isEmpty()) {
                response.setStatusCode(HttpStatus.FORBIDDEN);
                return false;
            }
            attributes.put(AuthAttributes.USER_ID, tokenData.getUserId());
            attributes.put(AuthAttributes.USERNAME, tokenData.getUsername());
            attributes.put(AuthAttributes.TOKEN, token);
            attributes.put(ATTR_ALLOWED_TOPICS, allowed);
            return true;
        } catch (DataAccessException e) {
            log.error("看板握手访问认证服务失败", e);
            response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
            return false;
        }
    }

    @Override
    public void afterHandshake(ServerHttpRequest request, ServerHttpResponse response,
                               WebSocketHandler wsHandler, Exception exception) {
        // 握手失败已在上一步写出状态码，无需额外处理
    }

    /**
     * 按既有权限裁剪可订阅主题，不新增权限种子。
     */
    public static Set<DashboardTopic> allowedTopics(List<String> perms) {
        Set<DashboardTopic> allowed = EnumSet.noneOf(DashboardTopic.class);
        if (perms == null) {
            return allowed;
        }
        for (DashboardTopic topic : DashboardTopic.values()) {
            if (perms.contains(topic.requiredPerm())) {
                allowed.add(topic);
            }
        }
        return allowed;
    }

    private String extractToken(ServerHttpRequest request) {
        try {
            return UriComponentsBuilder.fromUri(request.getURI())
                    .build()
                    .getQueryParams()
                    .getFirst(TOKEN_PARAM);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}