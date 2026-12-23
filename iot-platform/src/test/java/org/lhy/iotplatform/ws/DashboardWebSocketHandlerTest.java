package org.lhy.iotplatform.ws;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.config.WebSocketProperties;
import org.lhy.iotplatform.security.AuthAttributes;
import org.lhy.iotplatform.security.TokenData;
import org.lhy.iotplatform.security.TokenService;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DashboardWebSocketHandlerTest {

    private WebSocketProperties properties;
    private DashboardSessionRegistry registry;
    private TokenService tokenService;
    private ObjectMapper objectMapper;
    private DashboardWebSocketHandler handler;
    private WebSocketSession rawSession;
    private Map<String, Object> attributes;
    private List<String> sent;

    @BeforeEach
    void setUp() throws Exception {
        properties = new WebSocketProperties();
        registry = new DashboardSessionRegistry(properties);
        tokenService = mock(TokenService.class);
        objectMapper = new ObjectMapper().findAndRegisterModules();
        handler = new DashboardWebSocketHandler(registry, tokenService, objectMapper, properties);

        rawSession = mock(WebSocketSession.class);
        attributes = new HashMap<>();
        sent = new ArrayList<>();
        when(rawSession.getId()).thenReturn("session-1");
        when(rawSession.isOpen()).thenReturn(true);
        when(rawSession.getAttributes()).thenReturn(attributes);
        doAnswer(invocation -> {
            sent.add(((TextMessage) invocation.getArgument(0)).getPayload());
            return null;
        }).when(rawSession).sendMessage(any(TextMessage.class));
    }

    @Test
    void queryTokenHandshakeSendsWelcomeImmediately() throws Exception {
        authenticateAttributes(Set.of(DashboardTopic.values()));

        handler.afterConnectionEstablished(rawSession);

        JsonNode welcome = lastFrame();
        assertThat(welcome.get("type").asText()).isEqualTo("welcome");
        assertThat(welcome.get("payload").get("username").asText()).isEqualTo("admin");
        assertThat(welcome.get("payload").get("allowedTopics")).hasSize(3);
        assertThat(registry.get("session-1").isAuthenticated()).isTrue();
    }

    @Test
    void handshakeWithoutTokenWaitsForFirstFrameAuth() throws Exception {
        handler.afterConnectionEstablished(rawSession);

        assertThat(sent).isEmpty();
        assertThat(registry.get("session-1").isAuthenticated()).isFalse();
    }

    @Test
    void firstFrameAuthSuccessSendsWelcome() throws Exception {
        handler.afterConnectionEstablished(rawSession);
        when(tokenService.getTokenData("good")).thenReturn(new TokenData(1L, "admin", "管理员"));
        when(tokenService.getPermKeys(1L)).thenReturn(List.of("data:view", "device:view", "command:query"));

        receive("{\"type\":\"auth\",\"token\":\"good\"}");

        assertThat(lastFrame().get("type").asText()).isEqualTo("welcome");
        assertThat(registry.get("session-1").isAuthenticated()).isTrue();
    }

    @Test
    void firstFrameAuthFailureClosesSession() throws Exception {
        handler.afterConnectionEstablished(rawSession);
        when(tokenService.getTokenData("bad")).thenReturn(null);

        receive("{\"type\":\"auth\",\"token\":\"bad\"}");

        assertThat(lastFrame().get("type").asText()).isEqualTo("error");
        verify(rawSession).close(new CloseStatus(4001, "认证失败"));
        assertThat(registry.get("session-1")).isNull();
    }

    @Test
    void malformedJsonProducesErrorFrame() throws Exception {
        authenticatedSession();

        receive("not-json");

        assertThat(lastFrame().get("payload").get("code").asText()).isEqualTo("BAD_FRAME");
    }

    @Test
    void unknownActionProducesErrorFrame() throws Exception {
        authenticatedSession();

        receive("{\"type\":\"whatever\"}");

        assertThat(lastFrame().get("payload").get("code").asText()).isEqualTo("UNKNOWN_TYPE");
    }

    @Test
    void pingAndSubscribeRequireAuthentication() throws Exception {
        handler.afterConnectionEstablished(rawSession);

        receive("{\"type\":\"ping\"}");
        assertThat(lastFrame().get("payload").get("code").asText()).isEqualTo("UNAUTHENTICATED");

        receive("{\"type\":\"subscribe\",\"deviceIds\":[\"dev-1\"]}");
        assertThat(lastFrame().get("payload").get("code").asText()).isEqualTo("UNAUTHENTICATED");
    }

    @Test
    void pingAfterAuthReturnsPong() throws Exception {
        authenticatedSession();

        receive("{\"type\":\"ping\"}");

        assertThat(lastFrame().get("type").asText()).isEqualTo("pong");
    }

    @Test
    void subscribeAppliesDeviceAndTopicFilters() throws Exception {
        authenticatedSession();

        receive("{\"type\":\"subscribe\",\"deviceIds\":[\"dev-1\"],\"types\":[\"data\"]}");

        DashboardSession session = registry.get("session-1");
        assertThat(session.getDeviceFilter()).containsExactly("dev-1");
        assertThat(session.getTopicFilter()).containsExactly(DashboardTopic.DATA);
        assertThat(session.matches(DashboardTopic.DATA, "dev-1")).isTrue();
        assertThat(session.matches(DashboardTopic.DATA, "dev-2")).isFalse();
        assertThat(session.matches(DashboardTopic.DEVICE_STATUS, "dev-1")).isFalse();
        assertThat(lastFrame().get("type").asText()).isEqualTo("subscribed");
    }

    @Test
    void subscribeUnionsDevicesAndUnsubscribeRemovesThem() throws Exception {
        authenticatedSession();

        receive("{\"type\":\"subscribe\",\"deviceIds\":[\"dev-1\"]}");
        receive("{\"type\":\"subscribe\",\"deviceIds\":[\"dev-2\"]}");
        assertThat(registry.get("session-1").getDeviceFilter()).containsExactlyInAnyOrder("dev-1", "dev-2");

        receive("{\"type\":\"unsubscribe\",\"deviceIds\":[\"dev-1\"]}");
        assertThat(registry.get("session-1").getDeviceFilter()).containsExactly("dev-2");
        assertThat(lastFrame().get("type").asText()).isEqualTo("unsubscribed");
    }

    @Test
    void emptyArrayResetsFilterToAll() throws Exception {
        authenticatedSession();
        receive("{\"type\":\"subscribe\",\"deviceIds\":[\"dev-1\"],\"types\":[\"data\"]}");

        receive("{\"type\":\"subscribe\",\"deviceIds\":[],\"types\":[]}");

        DashboardSession session = registry.get("session-1");
        assertThat(session.getDeviceFilter()).isEmpty();
        assertThat(session.getTopicFilter()).isEmpty();
        assertThat(session.matches(DashboardTopic.DEVICE_STATUS, "dev-9")).isTrue();
    }

    @Test
    void absentFieldKeepsExistingFilter() throws Exception {
        authenticatedSession();
        receive("{\"type\":\"subscribe\",\"deviceIds\":[\"dev-1\"],\"types\":[\"data\"]}");

        receive("{\"type\":\"subscribe\",\"deviceIds\":[\"dev-2\"]}");

        DashboardSession session = registry.get("session-1");
        assertThat(session.getDeviceFilter()).containsExactlyInAnyOrder("dev-1", "dev-2");
        assertThat(session.getTopicFilter()).containsExactly(DashboardTopic.DATA);
    }

    @Test
    void unknownTopicIsRejectedWithoutChangingFilter() throws Exception {
        authenticatedSession();

        receive("{\"type\":\"subscribe\",\"types\":[\"nope\"]}");

        assertThat(lastFrame().get("payload").get("code").asText()).isEqualTo("BAD_SUBSCRIPTION");
        assertThat(registry.get("session-1").getTopicFilter()).isEmpty();
    }

    @Test
    void topicBeyondPermissionIsRejected() throws Exception {
        authenticateAttributes(Set.of(DashboardTopic.DATA));
        handler.afterConnectionEstablished(rawSession);

        receive("{\"type\":\"subscribe\",\"types\":[\"command_status\"]}");

        assertThat(lastFrame().get("payload").get("code").asText()).isEqualTo("BAD_SUBSCRIPTION");
        assertThat(registry.get("session-1").getTopicFilter()).isEmpty();
    }

    @Test
    void oversizedFrameIsRejected() throws Exception {
        authenticatedSession();
        properties.setMaxTextMessageBytes(8);

        receive("{\"type\":\"ping\"}");

        assertThat(lastFrame().get("payload").get("code").asText()).isEqualTo("MESSAGE_TOO_LARGE");
    }

    @Test
    void unauthenticatedSessionIsClosedAfterTimeout() throws Exception {
        properties.setAuthTimeoutMs(0);
        handler.afterConnectionEstablished(rawSession);

        handler.closeUnauthenticatedSessions();

        verify(rawSession).close(new CloseStatus(4002, "认证超时"));
        assertThat(registry.get("session-1")).isNull();
    }

    @Test
    void expiredTokenIsClosedOnRevalidation() throws Exception {
        authenticatedSession();
        when(tokenService.getTokenData("token-1")).thenReturn(null);

        handler.revalidateSessions();

        verify(rawSession).close(new CloseStatus(4003, "登录已失效"));
        assertThat(registry.get("session-1")).isNull();
    }

    @Test
    void connectionClosedRemovesSession() throws Exception {
        authenticatedSession();

        handler.afterConnectionClosed(rawSession, CloseStatus.NORMAL);

        assertThat(registry.get("session-1")).isNull();
    }

    @Test
    void transportErrorRemovesSessionAndCloses() throws Exception {
        authenticatedSession();

        handler.handleTransportError(rawSession, new java.io.IOException("broken pipe"));

        assertThat(registry.get("session-1")).isNull();
        verify(rawSession).close(CloseStatus.SERVER_ERROR);
    }

    private void authenticatedSession() {
        authenticateAttributes(Set.of(DashboardTopic.values()));
        handler.afterConnectionEstablished(rawSession);
        sent.clear();
    }

    private void authenticateAttributes(Set<DashboardTopic> topics) {
        attributes.put(AuthAttributes.USER_ID, 1L);
        attributes.put(AuthAttributes.USERNAME, "admin");
        attributes.put(AuthAttributes.TOKEN, "token-1");
        attributes.put(DashboardHandshakeInterceptor.ATTR_ALLOWED_TOPICS, topics);
    }

    private void receive(String payload) {
        handler.handleTextMessage(rawSession, new TextMessage(payload));
    }

    private JsonNode lastFrame() throws Exception {
        assertThat(sent).isNotEmpty();
        return objectMapper.readTree(sent.get(sent.size() - 1));
    }
}