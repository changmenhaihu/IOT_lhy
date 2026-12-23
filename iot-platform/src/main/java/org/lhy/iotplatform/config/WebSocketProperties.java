package org.lhy.iotplatform.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 实时看板 WebSocket 推送参数。
 */
@Data
@ConfigurationProperties(prefix = "iot.websocket")
public class WebSocketProperties {

    /** 关闭后不注册 WS 端点，业务事件照常发布但无消费方 */
    private boolean enabled = true;

    /** 握手路径，需与 AuthFilter 白名单一致 */
    private String path = "/ws/dashboard";

    /** 允许的 Origin，默认空数组即仅放行同源请求；跨域前端需显式配置域名白名单，"*" 放开全部 */
    private String[] allowedOrigins = {};

    /** 未带 query token 时，等待首帧 auth 的超时时间 */
    private long authTimeoutMs = 5000;

    /** 单会话最大并发数，超出握手返回 503 */
    private int maxSessions = 200;

    /** 单次发送阻塞上限，超时判定会话不可靠并断开 */
    private int sendTimeLimitMs = 10000;

    /** 单会话待发送缓冲字节上限，超出即断开慢客户端 */
    private int sendBufferSizeBytes = 512 * 1024;

    /** 已建连会话的 token 复核间隔，失效即断开 */
    private long sessionCheckIntervalMs = 60000;

    /** 容器级会话空闲超时，空闲连接由容器断开；<=0 表示沿用容器默认值 */
    private long sessionIdleTimeoutMs = 120000;

    /** 推送线程池核心线程数 */
    private int pushCoreSize = 2;

    /** 推送线程池最大线程数 */
    private int pushMaxSize = 4;

    /** 推送任务队列容量，满则丢弃并计数，绝不阻塞业务线程 */
    private int pushQueueCapacity = 2000;

    /** 单条消息最大文本字节数，超出拒收 */
    private int maxTextMessageBytes = 8 * 1024;
}