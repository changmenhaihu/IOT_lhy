package org.lhy.iotplatform.ws;

import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.WebSocketProperties;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;
import org.springframework.web.socket.handler.SessionLimitExceededException;

import java.io.IOException;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 单个看板会话：身份、权限裁剪后的可订阅主题、过滤条件与带背压保护的发送通道。
 * <p>过滤集合为空表示「不过滤」；集合用不可变快照整体替换，读多写少且无锁。</p>
 */
@Slf4j
@Getter
public class DashboardSession {

    private final String sessionId;
    private final WebSocketSession rawSession;
    private final ConcurrentWebSocketSessionDecorator sendChannel;
    private final long connectedAt = System.currentTimeMillis();

    private volatile boolean authenticated;
    private volatile Long userId;
    private volatile String username;
    private volatile String token;
    private volatile Set<DashboardTopic> allowedTopics = Set.of();
    private volatile Set<String> deviceFilter = Set.of();
    private volatile Set<DashboardTopic> topicFilter = Set.of();

    public DashboardSession(WebSocketSession session, WebSocketProperties properties) {
        this.rawSession = session;
        this.sessionId = session.getId();
        this.sendChannel = new ConcurrentWebSocketSessionDecorator(
                session, properties.getSendTimeLimitMs(), properties.getSendBufferSizeBytes());
    }

    /**
     * 认证通过后写入身份、令牌与权限允许的主题集合。
     */
    public void authenticate(Long userId, String username, String token, Set<DashboardTopic> allowedTopics) {
        this.userId = userId;
        this.username = username;
        this.token = token;
        this.allowedTopics = Set.copyOf(allowedTopics);
        this.authenticated = true;
    }

    /**
     * 权限变更后刷新可订阅主题，并丢弃越权的主题过滤项。
     */
    public void updateAllowedTopics(Set<DashboardTopic> topics) {
        Set<DashboardTopic> allowed = Set.copyOf(topics);
        this.allowedTopics = allowed;
        Set<DashboardTopic> current = topicFilter;
        if (!current.isEmpty()) {
            Set<DashboardTopic> retained = current.stream().filter(allowed::contains)
                    .collect(Collectors.toUnmodifiableSet());
            this.topicFilter = retained;
        }
    }

    public void updateFilters(Set<String> deviceIds, Set<DashboardTopic> topics) {
        this.deviceFilter = deviceIds == null ? Set.of() : Set.copyOf(deviceIds);
        this.topicFilter = topics == null ? Set.of() : Set.copyOf(topics);
    }

    /**
     * 是否应向本会话投递该消息：先按权限裁剪，再按订阅过滤。
     */
    public boolean matches(DashboardTopic topic, String deviceId) {
        if (!authenticated || !allowedTopics.contains(topic)) {
            return false;
        }
        Set<DashboardTopic> topics = topicFilter;
        if (!topics.isEmpty() && !topics.contains(topic)) {
            return false;
        }
        Set<String> devices = deviceFilter;
        return devices.isEmpty() || (deviceId != null && devices.contains(deviceId));
    }

    public boolean isOpen() {
        return rawSession.isOpen();
    }

    /**
     * 发送文本帧；缓冲或耗时超限由装饰器判定会话不可靠并主动断开，此处只记录不抛出。
     */
    public void send(String json) {
        if (!isOpen()) {
            return;
        }
        try {
            sendChannel.sendMessage(new TextMessage(json));
        } catch (IOException | IllegalStateException | SessionLimitExceededException e) {
            log.warn("看板会话发送失败，断开慢客户端 sessionId={} userId={}: {}",
                    sessionId, userId, e.toString());
            close(CloseStatus.SESSION_NOT_RELIABLE);
        }
    }

    public void close(CloseStatus status) {
        try {
            if (rawSession.isOpen()) {
                rawSession.close(status);
            }
        } catch (IOException e) {
            log.debug("关闭看板会话失败 sessionId={}: {}", sessionId, e.toString());
        }
    }
}