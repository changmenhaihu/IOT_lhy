package org.lhy.iotplatform.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.DeviceStatusProperties;
import org.lhy.iotplatform.dto.status.CollectorStatusEvent;
import org.lhy.iotplatform.dto.status.CollectorStatusMessage;
import org.lhy.iotplatform.dto.status.HeartbeatMessage;
import org.lhy.iotplatform.dto.status.HeartbeatUpdate;
import org.lhy.iotplatform.service.DeviceStatusService;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

@Slf4j
@Component
@RequiredArgsConstructor
public class DeviceStatusIngestor {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final Set<String> COLLECTOR_STATUSES = Set.of("ONLINE", "OFFLINE");
    private static final long WARN_INTERVAL_MS = 10_000L;
    private static final long POLL_TIMEOUT_MS = 200L;

    private final ObjectMapper objectMapper;
    private final DeviceStatusService deviceStatusService;
    private final DeviceStatusProperties properties;

    private final ConcurrentHashMap<String, HeartbeatUpdate> pendingHeartbeats = new ConcurrentHashMap<>();
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong lastDropWarnAt = new AtomicLong(0L);
    private final AtomicLong droppedSignalCount = new AtomicLong(0L);

    private ArrayBlockingQueue<StatusSignal> signals;
    private int batchSize;
    private Thread worker;

    @PostConstruct
    public void start() {
        int capacity = Math.max(1, properties.getQueueCapacity());
        batchSize = Math.max(1, properties.getBatchSize());
        signals = new ArrayBlockingQueue<>(capacity);
        running.set(true);
        worker = new Thread(this::consumeLoop, "device-status-consumer");
        worker.setDaemon(true);
        worker.start();
    }

    @PreDestroy
    public void stop() {
        running.set(false);
        Thread current = worker;
        if (current == null) {
            return;
        }
        try {
            current.join(2_000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public void onHeartbeat(String topicDeviceId, String payload) {
        if (topicDeviceId == null || topicDeviceId.isBlank() || payload == null) {
            log.warn("丢弃无效心跳消息 topicDeviceId={}", topicDeviceId);
            return;
        }
        HeartbeatMessage message;
        try {
            message = objectMapper.readValue(payload, HeartbeatMessage.class);
        } catch (Exception e) {
            log.warn("心跳消息解析失败 deviceId={}: {}", topicDeviceId, e.toString());
            return;
        }
        if (message == null || message.deviceId() == null
                || !topicDeviceId.equals(message.deviceId().trim())) {
            log.warn("丢弃设备编号不匹配的心跳 topicDeviceId={} payloadDeviceId={}",
                    topicDeviceId, message == null ? null : message.deviceId());
            return;
        }
        String collectorId = message.collectorId() == null ? "" : message.collectorId().trim();
        if (collectorId.isEmpty()) {
            log.warn("丢弃缺少 collectorId 的心跳 deviceId={}", topicDeviceId);
            return;
        }
        if (message.timestamp() == null || message.timestamp() <= 0) {
            log.warn("丢弃缺少有效时间戳的心跳 deviceId={}", topicDeviceId);
            return;
        }

        LocalDateTime receivedAt = nowMillis();
        Long lastSuccessEpoch = message.lastCollectSuccessAt();
        LocalDateTime lastCollectSuccessAt = lastSuccessEpoch == null || lastSuccessEpoch <= 0
                ? null : toLocalDateTime(lastSuccessEpoch);
        HeartbeatUpdate update = new HeartbeatUpdate(
                topicDeviceId,
                collectorId,
                Boolean.TRUE.equals(message.modbusReachable()),
                lastCollectSuccessAt,
                receivedAt
        );
        HeartbeatUpdate previous = pendingHeartbeats.put(topicDeviceId, update);
        if (previous == null && !signals.offer(new HeartbeatSignal(topicDeviceId))) {
            // 无条件移除：入队失败期间可能有更新的心跳覆盖了当前值且未再入队，只按值移除会留下永不被消费的条目
            pendingHeartbeats.remove(topicDeviceId);
            long dropped = droppedSignalCount.incrementAndGet();
            warnDrop("心跳队列已满，丢弃 deviceId=" + topicDeviceId + " 累计丢弃=" + dropped);
        }
    }

    /** 累计因队列满而丢弃的状态信号数，供监控/诊断读取。 */
    public long getDroppedSignalCount() {
        return droppedSignalCount.get();
    }

    public void onCollectorStatus(String topicCollectorId, String payload) {
        if (topicCollectorId == null || topicCollectorId.isBlank() || payload == null) {
            log.warn("丢弃无效采集器状态消息 topicCollectorId={}", topicCollectorId);
            return;
        }
        CollectorStatusMessage message;
        try {
            message = objectMapper.readValue(payload, CollectorStatusMessage.class);
        } catch (Exception e) {
            log.warn("采集器状态解析失败 collectorId={}: {}", topicCollectorId, e.toString());
            return;
        }
        if (message == null || message.collectorId() == null
                || !topicCollectorId.equals(message.collectorId().trim())) {
            log.warn("丢弃采集器编号不匹配的状态 topicCollectorId={} payloadCollectorId={}",
                    topicCollectorId, message == null ? null : message.collectorId());
            return;
        }
        String status = message.status() == null ? "" : message.status().trim().toUpperCase(Locale.ROOT);
        if (!COLLECTOR_STATUSES.contains(status)) {
            log.warn("丢弃非法采集器状态 collectorId={} status={}", topicCollectorId, message.status());
            return;
        }
        if (message.timestamp() == null || message.timestamp() <= 0) {
            log.warn("丢弃缺少有效时间戳的采集器状态 collectorId={}", topicCollectorId);
            return;
        }

        CollectorStatusEvent event = new CollectorStatusEvent(
                topicCollectorId,
                status,
                message.reason(),
                message.timestamp(),
                nowMillis()
        );
        if (!signals.offer(new CollectorStatusSignal(event))) {
            long dropped = droppedSignalCount.incrementAndGet();
            warnDrop("状态队列已满，丢弃 collectorStatus collectorId=" + topicCollectorId + " 累计丢弃=" + dropped);
        }
    }

    private void consumeLoop() {
        List<StatusSignal> drained = new ArrayList<>();
        while (running.get()) {
            try {
                StatusSignal first = signals.poll(POLL_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                if (first == null) {
                    continue;
                }
                drained.clear();
                drained.add(first);
                if (batchSize > 1) {
                    signals.drainTo(drained, batchSize - 1);
                }
                processBatch(drained);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.warn("设备状态消费线程异常: {}", e.toString());
            }
        }
    }

    private void processBatch(List<StatusSignal> batch) {
        List<HeartbeatUpdate> heartbeatBatch = new ArrayList<>();
        for (StatusSignal signal : batch) {
            if (signal instanceof HeartbeatSignal(String deviceId)) {
                HeartbeatUpdate update = pendingHeartbeats.remove(deviceId);
                if (update != null) {
                    heartbeatBatch.add(update);
                }
            } else if (signal instanceof CollectorStatusSignal(CollectorStatusEvent event)) {
                flushHeartbeats(heartbeatBatch);
                heartbeatBatch.clear();
                try {
                    deviceStatusService.handleCollectorStatus(event);
                } catch (Exception e) {
                    log.warn("处理采集器状态失败 collectorId={}: {}", event.collectorId(), e.toString());
                }
            }
        }
        flushHeartbeats(heartbeatBatch);
    }

    private void flushHeartbeats(List<HeartbeatUpdate> heartbeatBatch) {
        if (heartbeatBatch.isEmpty()) {
            return;
        }
        try {
            deviceStatusService.applyHeartbeats(List.copyOf(heartbeatBatch));
        } catch (Exception e) {
            log.warn("批量应用心跳失败 devices={}: {}", heartbeatBatch.size(), e.toString());
        }
    }

    private void warnDrop(String message) {
        long now = System.currentTimeMillis();
        long last = lastDropWarnAt.get();
        if (now - last >= WARN_INTERVAL_MS && lastDropWarnAt.compareAndSet(last, now)) {
            log.warn(message);
        }
    }

    private LocalDateTime nowMillis() {
        return LocalDateTime.now(ZONE).truncatedTo(ChronoUnit.MILLIS);
    }

    private LocalDateTime toLocalDateTime(long epochMs) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), ZONE);
    }

    private sealed interface StatusSignal permits HeartbeatSignal, CollectorStatusSignal {
    }

    private record HeartbeatSignal(String deviceId) implements StatusSignal {
    }

    private record CollectorStatusSignal(CollectorStatusEvent event) implements StatusSignal {
    }
}
