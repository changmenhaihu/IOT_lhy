package org.lhy.iotplatform.ws;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.WebSocketProperties;
import org.lhy.iotplatform.security.AuthAttributes;
import org.lhy.iotplatform.security.TokenData;
import org.lhy.iotplatform.security.TokenService;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 看板 WebSocket 端点：会话生命周期、首帧认证、订阅过滤与心跳应答。
 * <p>下行消息统一 {@link DashboardMessage} 信封；业务数据由 {@link DashboardPushService} 异步投递，
 * 本类只处理控制帧，避免在容器线程上做重活。</p>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DashboardWebSocketHandler extends TextWebSocketHandler {

    private static final CloseStatus CLOSE_AUTH_FAILED = new CloseStatus(4001, "认证失败");
    private static final CloseStatus CLOSE_AUTH_TIMEOUT = new CloseStatus(4002, "认证超时");
    private static final CloseStatus CLOSE_TOKEN_EXPIRED = new CloseStatus(4003, "登录已失效");

    private static final String ACTION_AUTH = "auth";
    private static final String ACTION_SUBSCRIBE = "subscribe";
    private static final String ACTION_UNSUBSCRIBE = "unsubscribe";
    private static final String ACTION_PING = "ping";

    private final DashboardSessionRegistry registry;
    private final TokenService tokenService;
    private final ObjectMapper objectMapper;
    private final WebSocketProperties properties;

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        session.setTextMessageSizeLimit(Math.max(1, properties.getMaxTextMessageBytes()));
        DashboardSession dashboardSession = registry.register(session);
        Map<String, Object> attributes = session.getAttributes();
        if (attributes.get(DashboardHandshakeInterceptor.ATTR_ALLOWED_TOPICS) instanceof Set<?> rawTopics) {
            dashboardSession.authenticate(
                    (Long) attributes.get(AuthAttributes.USER_ID),
                    (String) attributes.get(AuthAttributes.USERNAME),
                    (String) attributes.get(AuthAttributes.TOKEN),
                    castTopics(rawTopics));
            sendWelcome(dashboardSession);
            log.debug("看板会话已认证 sessionId={} username={}",
                    dashboardSession.getSessionId(), dashboardSession.getUsername());
        } else {
            log.debug("看板会话等待首帧认证 sessionId={} 超时={}ms",
                    dashboardSession.getSessionId(), properties.getAuthTimeoutMs());
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        DashboardSession dashboardSession = registry.get(session.getId());
        if (dashboardSession == null) {
            return;
        }
        if (message.getPayloadLength() > Math.max(1, properties.getMaxTextMessageBytes())) {
            send(dashboardSession, DashboardMessage.error("MESSAGE_TOO_LARGE", "上行消息超出大小限制"));
            return;
        }
        DashboardClientFrame frame = parse(message.getPayload());
        if (frame == null || frame.type() == null || frame.type().isBlank()) {
            send(dashboardSession, DashboardMessage.error("BAD_FRAME", "消息格式非法，需为 JSON 且含 type 字段"));
            return;
        }
        String action = frame.type().trim().toLowerCase(Locale.ROOT);
        switch (action) {
            case ACTION_AUTH -> handleAuth(dashboardSession, frame);
            case ACTION_SUBSCRIBE -> handleFilter(dashboardSession, frame, true);
            case ACTION_UNSUBSCRIBE -> handleFilter(dashboardSession, frame, false);
            case ACTION_PING -> {
                if (requireAuthenticated(dashboardSession)) {
                    send(dashboardSession, DashboardMessage.pong());
                }
            }
            default -> send(dashboardSession, DashboardMessage.error("UNKNOWN_TYPE", "未知消息类型: " + action));
        }
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        registry.remove(session.getId());
        log.debug("看板会话已断开 sessionId={} status={}", session.getId(), status);
    }

    @Override
    public void handleTransportError(WebSocketSession session, Throwable exception) {
        log.warn("看板会话传输异常 sessionId={}: {}", session.getId(), exception.toString());
        registry.remove(session.getId());
        try {
            if (session.isOpen()) {
                session.close(CloseStatus.SERVER_ERROR);
            }
        } catch (Exception e) {
            log.debug("关闭异常看板会话失败 sessionId={}: {}", session.getId(), e.toString());
        }
    }

    /**
     * 清理未在时限内完成首帧认证的会话，防止空连接长期占用配额。
     */
    @Scheduled(fixedDelay = 1000)
    public void closeUnauthenticatedSessions() {
        long timeout = Math.max(0, properties.getAuthTimeoutMs());
        long now = System.currentTimeMillis();
        for (DashboardSession session : registry.all()) {
            if (session.isAuthenticated() || now - session.getConnectedAt() < timeout) {
                continue;
            }
            send(session, DashboardMessage.error("AUTH_TIMEOUT", "未在时限内完成认证"));
            session.close(CLOSE_AUTH_TIMEOUT);
            registry.remove(session.getSessionId());
        }
    }

    /**
     * 周期性复核已建连会话的 token 与权限：失效即断开，权限变更即时收窄可订阅主题。
     * <p>认证服务抖动（Redis 不可用）时保留会话，避免误杀。</p>
     */
    @Scheduled(fixedDelayString = "${iot.websocket.session-check-interval-ms:60000}")
    public void revalidateSessions() {
        for (DashboardSession session : registry.all()) {
            if (!session.isAuthenticated()) {
                continue;
            }
            try {
                TokenData tokenData = tokenService.getTokenData(session.getToken());
                if (tokenData == null) {
                    expire(session);
                    continue;
                }
                Set<DashboardTopic> allowed =
                        DashboardHandshakeInterceptor.allowedTopics(tokenService.getPermKeys(tokenData.getUserId()));
                if (allowed.isEmpty()) {
                    expire(session);
                    continue;
                }
                session.updateAllowedTopics(allowed);
            } catch (DataAccessException e) {
                log.warn("看板会话复核访问认证服务失败，保留会话 sessionId={}: {}",
                        session.getSessionId(), e.toString());
            }
        }
    }

    private void expire(DashboardSession session) {
        send(session, DashboardMessage.error("TOKEN_EXPIRED", "登录已失效，请重新连接"));
        session.close(CLOSE_TOKEN_EXPIRED);
        registry.remove(session.getSessionId());
        log.info("看板会话登录失效已断开 sessionId={} userId={}", session.getSessionId(), session.getUserId());
    }

    private void handleAuth(DashboardSession session, DashboardClientFrame frame) {
        if (session.isAuthenticated()) {
            send(session, DashboardMessage.error("ALREADY_AUTHENTICATED", "会话已认证，无需重复 auth"));
            return;
        }
        String token = frame.token() == null ? "" : frame.token().trim();
        if (token.isEmpty()) {
            send(session, DashboardMessage.error("AUTH_FAILED", "缺少 token"));
            session.close(CLOSE_AUTH_FAILED);
            registry.remove(session.getSessionId());
            return;
        }
        try {
            TokenData tokenData = tokenService.getTokenData(token);
            if (tokenData == null) {
                rejectAuth(session, "登录已失效，请重新登录");
                return;
            }
            Set<DashboardTopic> allowed =
                    DashboardHandshakeInterceptor.allowedTopics(tokenService.getPermKeys(tokenData.getUserId()));
            if (allowed.isEmpty()) {
                rejectAuth(session, "权限不足，无法订阅看板消息");
                return;
            }
            session.authenticate(tokenData.getUserId(), tokenData.getUsername(), token, allowed);
            sendWelcome(session);
        } catch (DataAccessException e) {
            log.error("看板首帧认证访问认证服务失败 sessionId={}", session.getSessionId(), e);
            send(session, DashboardMessage.error("AUTH_UNAVAILABLE", "认证服务不可用，请稍后重试"));
        }
    }

    private void rejectAuth(DashboardSession session, String message) {
        send(session, DashboardMessage.error("AUTH_FAILED", message));
        session.close(CLOSE_AUTH_FAILED);
        registry.remove(session.getSessionId());
    }

    private void handleFilter(DashboardSession session, DashboardClientFrame frame, boolean add) {
        if (!requireAuthenticated(session)) {
            return;
        }
        Set<DashboardTopic> requestedTopics;
        try {
            requestedTopics = resolveTopics(session, frame.types());
        } catch (IllegalArgumentException e) {
            send(session, DashboardMessage.error("BAD_SUBSCRIPTION", e.getMessage()));
            return;
        }
        Set<String> requestedDevices = resolveDevices(frame.deviceIds());

        Set<String> devices = merge(session.getDeviceFilter(), requestedDevices, add);
        Set<DashboardTopic> topics = mergeTopics(session.getTopicFilter(), requestedTopics, add);
        session.updateFilters(devices, topics);

        String type = add ? DashboardMessage.TYPE_SUBSCRIBED : DashboardMessage.TYPE_UNSUBSCRIBED;
        send(session, DashboardMessage.of(type, filterPayload(session)));
    }

    /**
     * null 表示该维度不变；空数组表示重置为不过滤；否则校验主题合法性与权限。
     */
    private Set<DashboardTopic> resolveTopics(DashboardSession session, List<String> raw) {
        if (raw == null) {
            return null;
        }
        Set<DashboardTopic> topics = EnumSet.noneOf(DashboardTopic.class);
        for (String code : raw) {
            DashboardTopic topic = DashboardTopic.fromCode(code);
            if (topic == null) {
                throw new IllegalArgumentException("未知主题: " + code);
            }
            if (!session.getAllowedTopics().contains(topic)) {
                throw new IllegalArgumentException("无权订阅主题: " + topic.code());
            }
            topics.add(topic);
        }
        return topics;
    }

    private Set<String> resolveDevices(List<String> raw) {
        if (raw == null) {
            return null;
        }
        Set<String> devices = new LinkedHashSet<>();
        for (String deviceId : raw) {
            if (deviceId != null && !deviceId.isBlank()) {
                devices.add(deviceId.trim());
            }
        }
        return devices;
    }

    private Set<String> merge(Set<String> current, Set<String> requested, boolean add) {
        if (requested == null) {
            return current;
        }
        if (requested.isEmpty()) {
            return Set.of();
        }
        Set<String> merged = new LinkedHashSet<>(current);
        if (add) {
            merged.addAll(requested);
        } else {
            merged.removeAll(requested);
        }
        return Set.copyOf(merged);
    }

    private Set<DashboardTopic> mergeTopics(Set<DashboardTopic> current, Set<DashboardTopic> requested, boolean add) {
        if (requested == null) {
            return current;
        }
        if (requested.isEmpty()) {
            return Set.of();
        }
        Set<DashboardTopic> merged = EnumSet.noneOf(DashboardTopic.class);
        merged.addAll(current);
        if (add) {
            merged.addAll(requested);
        } else {
            merged.removeAll(requested);
        }
        return merged;
    }

    private boolean requireAuthenticated(DashboardSession session) {
        if (session.isAuthenticated()) {
            return true;
        }
        send(session, DashboardMessage.error("UNAUTHENTICATED", "请先完成认证"));
        return false;
    }

    private void sendWelcome(DashboardSession session) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sessionId", session.getSessionId());
        payload.put("username", session.getUsername());
        payload.put("allowedTopics", codes(session.getAllowedTopics()));
        payload.putAll(filterPayload(session));
        send(session, DashboardMessage.of(DashboardMessage.TYPE_WELCOME, payload));
    }

    private Map<String, Object> filterPayload(DashboardSession session) {
        return Map.of(
                "deviceIds", new ArrayList<>(new TreeSet<>(session.getDeviceFilter())),
                "topics", codes(session.getTopicFilter()));
    }

    private List<String> codes(Set<DashboardTopic> topics) {
        return topics.stream().map(DashboardTopic::code).sorted().toList();
    }

    private void send(DashboardSession session, DashboardMessage message) {
        try {
            session.send(objectMapper.writeValueAsString(message));
        } catch (JsonProcessingException e) {
            log.warn("看板控制消息序列化失败 type={}: {}", message.type(), e.getOriginalMessage());
        }
    }

    private DashboardClientFrame parse(String payload) {
        try {
            return objectMapper.readValue(payload, DashboardClientFrame.class);
        } catch (JsonProcessingException e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private Set<DashboardTopic> castTopics(Set<?> raw) {
        return (Set<DashboardTopic>) raw;
    }
}