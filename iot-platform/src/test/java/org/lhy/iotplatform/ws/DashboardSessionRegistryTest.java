package org.lhy.iotplatform.ws;

import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.config.WebSocketProperties;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DashboardSessionRegistryTest {

    @Test
    void shutdownClosesAllSessionsAndClearsRegistry() throws Exception {
        DashboardSessionRegistry registry = new DashboardSessionRegistry(new WebSocketProperties());
        WebSocketSession first = rawSession("s-1");
        WebSocketSession second = rawSession("s-2");
        registry.register(first);
        registry.register(second);

        registry.closeAllSessions();

        verify(first).close(CloseStatus.GOING_AWAY);
        verify(second).close(CloseStatus.GOING_AWAY);
        assertThat(registry.size()).isZero();
        assertThat(registry.get("s-1")).isNull();
        assertThat(registry.get("s-2")).isNull();
    }

    @Test
    void shutdownOnEmptyRegistryIsNoOp() {
        DashboardSessionRegistry registry = new DashboardSessionRegistry(new WebSocketProperties());

        registry.closeAllSessions();

        assertThat(registry.size()).isZero();
    }

    @Test
    void fullRegistryRejectsFurtherSessions() {
        WebSocketProperties properties = new WebSocketProperties();
        properties.setMaxSessions(1);
        DashboardSessionRegistry registry = new DashboardSessionRegistry(properties);
        assertThat(registry.isFull()).isFalse();

        registry.register(rawSession("s-1"));

        assertThat(registry.isFull()).isTrue();
    }

    @Test
    void removeOnlyAffectsTargetSession() {
        DashboardSessionRegistry registry = new DashboardSessionRegistry(new WebSocketProperties());
        registry.register(rawSession("s-1"));
        registry.register(rawSession("s-2"));

        registry.remove("s-1");

        assertThat(registry.get("s-1")).isNull();
        assertThat(registry.get("s-2")).isNotNull();
        assertThat(registry.size()).isEqualTo(1);
    }

    private WebSocketSession rawSession(String id) {
        WebSocketSession session = mock(WebSocketSession.class);
        when(session.getId()).thenReturn(id);
        when(session.isOpen()).thenReturn(true);
        return session;
    }
}