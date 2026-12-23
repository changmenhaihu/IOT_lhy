package org.lhy.iotplatform.ws;

import java.time.Instant;
import java.util.Map;

/**
 * 服务端下行统一信封：{@code {type, timestamp, payload}}。
 * <p>timestamp 为服务端 epoch 毫秒；payload 按 type 变化，控制类消息用简单 Map。</p>
 */
public record DashboardMessage(String type, long timestamp, Object payload) {

    public static final String TYPE_WELCOME = "welcome";
    public static final String TYPE_SUBSCRIBED = "subscribed";
    public static final String TYPE_UNSUBSCRIBED = "unsubscribed";
    public static final String TYPE_ERROR = "error";
    public static final String TYPE_PONG = "pong";

    public static DashboardMessage of(String type, Object payload) {
        return new DashboardMessage(type, Instant.now().toEpochMilli(), payload);
    }

    public static DashboardMessage of(String type, long timestamp, Object payload) {
        return new DashboardMessage(type, timestamp, payload);
    }

    public static DashboardMessage error(String code, String message) {
        return of(TYPE_ERROR, Map.of("code", code, "message", message));
    }

    public static DashboardMessage pong() {
        return of(TYPE_PONG, Map.of());
    }
}