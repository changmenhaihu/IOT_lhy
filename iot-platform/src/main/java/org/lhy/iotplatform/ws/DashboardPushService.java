package org.lhy.iotplatform.ws;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.dto.command.CommandStatusResponse;
import org.lhy.iotplatform.dto.dashboard.DeviceStatusPayload;
import org.lhy.iotplatform.dto.dashboard.RealtimeDataItem;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 看板推送唯一出口：序列化一次，按会话权限与订阅过滤后异步投递。
 * <p>推送线程池与业务线程隔离，队列满即丢弃并计数，绝不阻塞 MQTT 回调或入库 flush；
 * 单会话缓冲/耗时超限由 {@link DashboardSession} 的装饰器断开慢客户端。</p>
 */
@Slf4j
@Component
public class DashboardPushService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final long DROP_LOG_INTERVAL_MS = 60_000L;

    private final DashboardSessionRegistry registry;
    private final ObjectMapper objectMapper;
    private final ThreadPoolTaskExecutor pushExecutor;

    private final AtomicLong dropped = new AtomicLong();
    private volatile long lastDropLogAt;

    public DashboardPushService(DashboardSessionRegistry registry,
                                ObjectMapper objectMapper,
                                @Qualifier("dashboardPushExecutor") ThreadPoolTaskExecutor pushExecutor) {
        this.registry = registry;
        this.objectMapper = objectMapper;
        this.pushExecutor = pushExecutor;
    }

    /**
     * 实时数据按 deviceId 分组下发，保证按设备订阅的会话只收到自己关心的设备。
     */
    public void pushData(List<RealtimeDataItem> items) {
        if (items == null || items.isEmpty() || registry.size() == 0) {
            return;
        }
        Map<String, List<RealtimeDataItem>> grouped = new LinkedHashMap<>();
        for (RealtimeDataItem item : items) {
            if (item == null || item.deviceId() == null) {
                continue;
            }
            grouped.computeIfAbsent(item.deviceId(), key -> new ArrayList<>()).add(item);
        }
        long now = System.currentTimeMillis();
        grouped.forEach((deviceId, group) ->
                deliver(DashboardTopic.DATA, deviceId, now, Map.of("deviceId", deviceId, "items", group)));
    }

    public void pushDeviceStatus(DeviceStatusPayload payload) {
        if (payload == null || registry.size() == 0) {
            return;
        }
        deliver(DashboardTopic.DEVICE_STATUS, payload.deviceId(),
                toEpochMillis(payload.changedAt()), payload);
    }

    public void pushCommandStatus(CommandStatusResponse command, LocalDateTime changedAt) {
        if (command == null || registry.size() == 0) {
            return;
        }
        deliver(DashboardTopic.COMMAND_STATUS, command.deviceId(), toEpochMillis(changedAt), command);
    }

    /**
     * 累计因推送队列满而丢弃的消息数，供监控与测试断言。
     */
    public long droppedCount() {
        return dropped.get();
    }

    private void deliver(DashboardTopic topic, String deviceId, long timestamp, Object payload) {
        String json = serialize(DashboardMessage.of(topic.code(), timestamp, payload));
        if (json == null) {
            return;
        }
        for (DashboardSession session : registry.all()) {
            if (!session.matches(topic, deviceId)) {
                continue;
            }
            try {
                pushExecutor.execute(() -> session.send(json));
            } catch (RejectedExecutionException e) {
                recordDrop();
            }
        }
    }

    private String serialize(DashboardMessage message) {
        try {
            return objectMapper.writeValueAsString(message);
        } catch (JsonProcessingException e) {
            log.warn("看板消息序列化失败 type={}: {}", message.type(), e.getOriginalMessage());
            return null;
        }
    }

    private void recordDrop() {
        long total = dropped.incrementAndGet();
        long now = System.currentTimeMillis();
        if (now - lastDropLogAt >= DROP_LOG_INTERVAL_MS) {
            lastDropLogAt = now;
            log.warn("看板推送队列已满，丢弃消息 累计丢弃={}", total);
        }
    }

    private long toEpochMillis(LocalDateTime value) {
        return value == null ? System.currentTimeMillis() : value.atZone(ZONE).toInstant().toEpochMilli();
    }
}