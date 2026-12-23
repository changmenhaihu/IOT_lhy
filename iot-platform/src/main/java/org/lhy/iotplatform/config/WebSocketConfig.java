package org.lhy.iotplatform.config;

import jakarta.servlet.ServletContext;
import jakarta.websocket.server.ServerContainer;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.ws.DashboardHandshakeInterceptor;
import org.lhy.iotplatform.ws.DashboardWebSocketHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;
import org.springframework.web.socket.server.standard.ServletServerContainerFactoryBean;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 实时看板 WebSocket 端点注册与推送线程池。
 * <p>推送线程池与业务线程完全隔离：队列满时抛 {@link java.util.concurrent.RejectedExecutionException}
 * 由推送服务计数丢弃，绝不回压到 MQTT 回调或入库 flush。</p>
 */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
public class WebSocketConfig implements WebSocketConfigurer {

    private final DashboardWebSocketHandler dashboardWebSocketHandler;
    private final DashboardHandshakeInterceptor dashboardHandshakeInterceptor;
    private final WebSocketProperties properties;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        // 开关只控制端点是否暴露；推送线程池等 Bean 始终注册，
        // 避免 enabled=false 时无条件注册的推送服务因缺 Bean 启动失败。
        if (!properties.isEnabled()) {
            return;
        }
        registry.addHandler(dashboardWebSocketHandler, properties.getPath())
                .addInterceptors(dashboardHandshakeInterceptor)
                .setAllowedOrigins(properties.getAllowedOrigins());
    }

    /**
     * 容器级 WebSocket 参数：空闲超时与文本帧缓冲上限，对全部 WS 端点生效。
     * 空闲超时 <=0 时不覆盖容器默认值。
     */
    @Bean
    public ServletServerContainerFactoryBean webSocketContainer() {
        ServletServerContainerFactoryBean container = new LenientServerContainerFactoryBean();
        container.setMaxTextMessageBufferSize(Math.max(1, properties.getMaxTextMessageBytes()));
        if (properties.getSessionIdleTimeoutMs() > 0) {
            container.setMaxSessionIdleTimeout(properties.getSessionIdleTimeoutMs());
        }
        return container;
    }

    /**
     * 原生工厂在 ServletContext 缺少 {@code ServerContainer} 属性时直接抛异常，
     * 会连带 MockMvc 类测试（模拟 Servlet 容器，无该属性）的共享上下文启动失败。
     * 此处仅在真实容器就绪时应用参数，模拟环境静默跳过。
     */
    static class LenientServerContainerFactoryBean extends ServletServerContainerFactoryBean {

        private ServletContext servletContext;

        @Override
        public void setServletContext(ServletContext servletContext) {
            this.servletContext = servletContext;
            super.setServletContext(servletContext);
        }

        @Override
        public void afterPropertiesSet() {
            if (servletContext != null
                    && servletContext.getAttribute(ServerContainer.class.getName()) != null) {
                super.afterPropertiesSet();
            }
        }
    }

    @Bean(name = "dashboardPushExecutor")
    public ThreadPoolTaskExecutor dashboardPushExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(Math.max(1, properties.getPushCoreSize()));
        executor.setMaxPoolSize(Math.max(Math.max(1, properties.getPushCoreSize()), properties.getPushMaxSize()));
        executor.setQueueCapacity(Math.max(1, properties.getPushQueueCapacity()));
        executor.setThreadNamePrefix("dashboard-push-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(false);
        executor.setAwaitTerminationSeconds(5);
        executor.initialize();
        return executor;
    }
}