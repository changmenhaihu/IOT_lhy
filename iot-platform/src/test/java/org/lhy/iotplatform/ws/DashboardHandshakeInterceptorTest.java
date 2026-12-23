package org.lhy.iotplatform.ws;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.config.WebSocketProperties;
import org.lhy.iotplatform.security.AuthAttributes;
import org.lhy.iotplatform.security.TokenData;
import org.lhy.iotplatform.security.TokenService;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.socket.WebSocketSession;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DashboardHandshakeInterceptorTest {

    private TokenService tokenService;
    private WebSocketProperties properties;
    private DashboardSessionRegistry registry;
    private DashboardHandshakeInterceptor interceptor;
    private MockHttpServletResponse response;
    private Map<String, Object> attributes;

    @BeforeEach
    void setUp() {
        tokenService = mock(TokenService.class);
        properties = new WebSocketProperties();
        registry = new DashboardSessionRegistry(properties);
        interceptor = new DashboardHandshakeInterceptor(tokenService, properties, registry);
        response = new MockHttpServletResponse();
        attributes = new HashMap<>();
    }

    @Test
    void validTokenPopulatesIdentityAndAllowedTopics() {
        when(tokenService.getTokenData("good")).thenReturn(new TokenData(1L, "admin", "管理员"));
        when(tokenService.getPermKeys(1L)).thenReturn(List.of("data:view", "device:view", "command:query"));

        boolean accepted = handshake("token=good");

        assertThat(accepted).isTrue();
        assertThat(attributes.get(AuthAttributes.USER_ID)).isEqualTo(1L);
        assertThat(attributes.get(AuthAttributes.USERNAME)).isEqualTo("admin");
        assertThat(attributes.get(AuthAttributes.TOKEN)).isEqualTo("good");
        assertThat(topics()).containsExactlyInAnyOrder(DashboardTopic.values());
        assertThat(attributes.get(DashboardHandshakeInterceptor.ATTR_PENDING_AUTH)).isNull();
    }

    @Test
    void permissionsAreNarrowedToGrantedTopics() {
        when(tokenService.getTokenData("limited")).thenReturn(new TokenData(2L, "viewer", "只读"));
        when(tokenService.getPermKeys(2L)).thenReturn(List.of("data:view"));

        assertThat(handshake("token=limited")).isTrue();
        assertThat(topics()).containsExactly(DashboardTopic.DATA);
    }

    @Test
    void invalidTokenRejectsWith401() {
        when(tokenService.getTokenData("bad")).thenReturn(null);

        assertThat(handshake("token=bad")).isFalse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.UNAUTHORIZED.value());
    }

    @Test
    void tokenWithoutAnyDashboardPermissionRejectsWith403() {
        when(tokenService.getTokenData("noperm")).thenReturn(new TokenData(3L, "guest", "访客"));
        when(tokenService.getPermKeys(3L)).thenReturn(List.of("task:view"));

        assertThat(handshake("token=noperm")).isFalse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.FORBIDDEN.value());
    }

    @Test
    void missingTokenAllowsHandshakeAndMarksPendingAuth() {
        assertThat(handshake(null)).isTrue();
        assertThat(attributes.get(DashboardHandshakeInterceptor.ATTR_PENDING_AUTH)).isEqualTo(Boolean.TRUE);
        assertThat(attributes.get(AuthAttributes.USER_ID)).isNull();
    }

    @Test
    void fullRegistryRejectsWith503() {
        properties.setMaxSessions(1);
        WebSocketSession existing = mock(WebSocketSession.class);
        when(existing.getId()).thenReturn("occupied");
        registry.register(existing);

        assertThat(handshake("token=good")).isFalse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
    }

    @Test
    void authServiceFailureRejectsWith503() {
        when(tokenService.getTokenData("good")).thenThrow(new DataAccessResourceFailureException("redis down"));

        assertThat(handshake("token=good")).isFalse();
        assertThat(response.getStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
    }

    @Test
    void unknownPermissionListYieldsNoTopic() {
        assertThat(DashboardHandshakeInterceptor.allowedTopics(null)).isEmpty();
        assertThat(DashboardHandshakeInterceptor.allowedTopics(List.of())).isEmpty();
    }

    private boolean handshake(String query) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", properties.getPath());
        request.setQueryString(query);
        return interceptor.beforeHandshake(
                new ServletServerHttpRequest(request),
                new ServletServerHttpResponse(response),
                mock(org.springframework.web.socket.WebSocketHandler.class),
                attributes);
    }

    @SuppressWarnings("unchecked")
    private Set<DashboardTopic> topics() {
        return (Set<DashboardTopic>) attributes.get(DashboardHandshakeInterceptor.ATTR_ALLOWED_TOPICS);
    }
}