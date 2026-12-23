package org.lhy.iotplatform.ws;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.config.WebSocketProperties;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DashboardSessionTest {

    private WebSocketSession rawSession;
    private DashboardSession session;

    @BeforeEach
    void setUp() {
        rawSession = mock(WebSocketSession.class);
        when(rawSession.getId()).thenReturn("session-1");
        when(rawSession.isOpen()).thenReturn(true);
        session = new DashboardSession(rawSession, new WebSocketProperties());
    }

    @Test
    void unauthenticatedSessionMatchesNothing() {
        assertThat(session.matches(DashboardTopic.DATA, "dev-1")).isFalse();
    }

    @Test
    void permissionNarrowsReceivableTopics() {
        session.authenticate(1L, "admin", "token", Set.of(DashboardTopic.DATA));

        assertThat(session.matches(DashboardTopic.DATA, "dev-1")).isTrue();
        assertThat(session.matches(DashboardTopic.DEVICE_STATUS, "dev-1")).isFalse();
        assertThat(session.matches(DashboardTopic.COMMAND_STATUS, "dev-1")).isFalse();
    }

    @Test
    void emptyFiltersMeanNoRestriction() {
        session.authenticate(1L, "admin", "token", Set.of(DashboardTopic.values()));

        assertThat(session.matches(DashboardTopic.DATA, "dev-1")).isTrue();
        assertThat(session.matches(DashboardTopic.DATA, "dev-2")).isTrue();
        assertThat(session.matches(DashboardTopic.DEVICE_STATUS, "dev-2")).isTrue();
    }

    @Test
    void deviceFilterNarrowsDelivery() {
        session.authenticate(1L, "admin", "token", Set.of(DashboardTopic.values()));
        session.updateFilters(Set.of("dev-1"), Set.of());

        assertThat(session.matches(DashboardTopic.DATA, "dev-1")).isTrue();
        assertThat(session.matches(DashboardTopic.DATA, "dev-2")).isFalse();
    }

    @Test
    void topicFilterNarrowsDelivery() {
        session.authenticate(1L, "admin", "token", Set.of(DashboardTopic.values()));
        session.updateFilters(Set.of(), Set.of(DashboardTopic.DEVICE_STATUS));

        assertThat(session.matches(DashboardTopic.DEVICE_STATUS, "dev-1")).isTrue();
        assertThat(session.matches(DashboardTopic.DATA, "dev-1")).isFalse();
    }

    @Test
    void shrinkingPermissionsDropsUnauthorizedTopicFilter() {
        session.authenticate(1L, "admin", "token", Set.of(DashboardTopic.values()));
        session.updateFilters(Set.of(), Set.of(DashboardTopic.DATA, DashboardTopic.COMMAND_STATUS));

        session.updateAllowedTopics(Set.of(DashboardTopic.DATA));

        assertThat(session.getTopicFilter()).containsExactly(DashboardTopic.DATA);
        assertThat(session.matches(DashboardTopic.COMMAND_STATUS, "dev-1")).isFalse();
    }

    @Test
    void sendWritesTextFrame() throws Exception {
        session.authenticate(1L, "admin", "token", Set.of(DashboardTopic.values()));

        session.send("{\"type\":\"pong\"}");

        verify(rawSession).sendMessage(any(TextMessage.class));
    }

    @Test
    void sendOnClosedSessionIsNoOp() throws Exception {
        when(rawSession.isOpen()).thenReturn(false);

        session.send("{\"type\":\"pong\"}");

        verify(rawSession, never()).sendMessage(any(TextMessage.class));
    }

    @Test
    void bufferOverflowDisconnectsSlowClientWithoutBlocking() throws Exception {
        WebSocketProperties properties = new WebSocketProperties();
        properties.setSendBufferSizeBytes(16);
        properties.setSendTimeLimitMs(60000);
        WebSocketSession slowRaw = mock(WebSocketSession.class);
        when(slowRaw.getId()).thenReturn("slow-1");
        when(slowRaw.isOpen()).thenReturn(true);
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(invocation -> {
            started.countDown();
            release.await(10, TimeUnit.SECONDS);
            return null;
        }).when(slowRaw).sendMessage(any(TextMessage.class));
        DashboardSession slow = new DashboardSession(slowRaw, properties);

        Thread writer = new Thread(() -> {
            try {
                slow.send("{\"type\":\"data\",\"payload\":\"first\"}");
            } catch (RuntimeException ignored) {
                // 装饰器判定超限后可能抛出，不影响断言
            }
        });
        writer.start();
        assertThat(started.await(5, TimeUnit.SECONDS)).isTrue();

        long begin = System.nanoTime();
        slow.send("{\"type\":\"data\",\"payload\":\"second-frame-exceeds-buffer-limit\"}");
        long elapsedMs = (System.nanoTime() - begin) / 1_000_000;

        assertThat(elapsedMs).isLessThan(2000);
        verify(slowRaw, atLeastOnce()).close(CloseStatus.SESSION_NOT_RELIABLE);
        release.countDown();
        writer.join(5000);
    }
}