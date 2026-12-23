package org.lhy.iotplatform.ws;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.WebSocketProperties;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 看板会话注册表：握手成功后登记，断开后移除，推送时遍历快照。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DashboardSessionRegistry {

    private final WebSocketProperties properties;
    private final Map<String, DashboardSession> sessions = new ConcurrentHashMap<>();

    public boolean isFull() {
        return sessions.size() >= Math.max(1, properties.getMaxSessions());
    }

    public DashboardSession register(WebSocketSession session) {
        DashboardSession dashboardSession = new DashboardSession(session, properties);
        sessions.put(dashboardSession.getSessionId(), dashboardSession);
        return dashboardSession;
    }

    public DashboardSession get(String sessionId) {
        return sessionId == null ? null : sessions.get(sessionId);
    }

    public void remove(String sessionId) {
        if (sessionId != null) {
            sessions.remove(sessionId);
        }
    }

    public Collection<DashboardSession> all() {
        return sessions.values();
    }

    public int size() {
        return sessions.size();
    }

    /**
     * 应用停机时显式关闭全部会话（1001 GOING_AWAY）并清空注册表，
     * 避免连接悬挂到容器强制断开；推送线程池由 Spring 生命周期另行关闭。
     */
    @PreDestroy
    public void closeAllSessions() {
        int count = sessions.size();
        for (DashboardSession session : sessions.values()) {
            session.close(CloseStatus.GOING_AWAY);
        }
        sessions.clear();
        if (count > 0) {
            log.info("应用停机，已关闭 {} 个看板会话", count);
        }
    }
}