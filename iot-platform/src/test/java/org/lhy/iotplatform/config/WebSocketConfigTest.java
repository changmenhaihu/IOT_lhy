package org.lhy.iotplatform.config;

import jakarta.websocket.server.ServerContainer;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.ws.DashboardHandshakeInterceptor;
import org.lhy.iotplatform.ws.DashboardWebSocketHandler;
import org.springframework.mock.web.MockServletContext;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistration;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WebSocketConfigTest {

    private final DashboardWebSocketHandler handler = mock(DashboardWebSocketHandler.class);
    private final DashboardHandshakeInterceptor interceptor = mock(DashboardHandshakeInterceptor.class);

    @Test
    void disabledSkipsEndpointRegistration() {
        WebSocketProperties properties = new WebSocketProperties();
        properties.setEnabled(false);
        WebSocketHandlerRegistry registry = mock(WebSocketHandlerRegistry.class);

        new WebSocketConfig(handler, interceptor, properties).registerWebSocketHandlers(registry);

        verifyNoInteractions(registry);
    }

    @Test
    void enabledRegistersHandlerWithInterceptorAndOrigins() {
        WebSocketProperties properties = new WebSocketProperties();
        WebSocketHandlerRegistry registry = mock(WebSocketHandlerRegistry.class);
        WebSocketHandlerRegistration registration = mock(WebSocketHandlerRegistration.class);
        when(registry.addHandler(any(), any(String[].class))).thenReturn(registration);
        when(registration.addInterceptors(any())).thenReturn(registration);

        new WebSocketConfig(handler, interceptor, properties).registerWebSocketHandlers(registry);

        verify(registry).addHandler(handler, properties.getPath());
        verify(registration).addInterceptors(interceptor);
        verify(registration).setAllowedOrigins(properties.getAllowedOrigins());
    }

    @Test
    void pushExecutorExistsEvenWhenEndpointDisabled() {
        WebSocketProperties properties = new WebSocketProperties();
        properties.setEnabled(false);

        ThreadPoolTaskExecutor executor =
                new WebSocketConfig(handler, interceptor, properties).dashboardPushExecutor();

        assertThat(executor).isNotNull();
        assertThat(executor.getCorePoolSize()).isEqualTo(properties.getPushCoreSize());
        executor.shutdown();
    }

    @Test
    void defaultOriginsAllowSameOriginOnly() {
        assertThat(new WebSocketProperties().getAllowedOrigins()).isEmpty();
    }

    @Test
    void containerAppliesIdleTimeoutAndTextBufferLimit() {
        WebSocketProperties properties = new WebSocketProperties();
        ServletServerContainerFactoryBean factory =
                new WebSocketConfig(handler, interceptor, properties).webSocketContainer();
        MockServletContext servletContext = new MockServletContext();
        ServerContainer serverContainer = mock(ServerContainer.class);
        servletContext.setAttribute(ServerContainer.class.getName(), serverContainer);
        factory.setServletContext(servletContext);

        factory.afterPropertiesSet();

        verify(serverContainer).setDefaultMaxSessionIdleTimeout(properties.getSessionIdleTimeoutMs());
        verify(serverContainer).setDefaultMaxTextMessageBufferSize(properties.getMaxTextMessageBytes());
    }

    @Test
    void nonPositiveIdleTimeoutKeepsContainerDefault() {
        WebSocketProperties properties = new WebSocketProperties();
        properties.setSessionIdleTimeoutMs(0);
        ServletServerContainerFactoryBean factory =
                new WebSocketConfig(handler, interceptor, properties).webSocketContainer();
        MockServletContext servletContext = new MockServletContext();
        ServerContainer serverContainer = mock(ServerContainer.class);
        servletContext.setAttribute(ServerContainer.class.getName(), serverContainer);
        factory.setServletContext(servletContext);

        factory.afterPropertiesSet();

        verify(serverContainer, never()).setDefaultMaxSessionIdleTimeout(anyLong());
        verify(serverContainer).setDefaultMaxTextMessageBufferSize(properties.getMaxTextMessageBytes());
    }

    @Test
    void mockServletEnvironmentWithoutServerContainerIsTolerated() {
        WebSocketProperties properties = new WebSocketProperties();
        ServletServerContainerFactoryBean factory =
                new WebSocketConfig(handler, interceptor, properties).webSocketContainer();
        factory.setServletContext(new MockServletContext());

        factory.afterPropertiesSet();

        assertThat(factory.getObject()).isNull();
    }
}