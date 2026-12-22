package org.lhy.iotplatform.command;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.CommandProperties;
import org.lhy.iotplatform.dto.command.CommandAckEvent;
import org.lhy.iotplatform.dto.command.CommandAckMessage;
import org.lhy.iotplatform.service.DeviceCommandService;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

@Slf4j
@Component
@RequiredArgsConstructor
public class CommandAckIngestor {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final Set<String> ACK_STATUSES = Set.of("SUCCESS", "FAILED");
    private static final int MAX_COMMAND_ID_LENGTH = 36;
    private static final int MAX_ERROR_CODE_LENGTH = 64;
    private static final int MAX_ERROR_MESSAGE_LENGTH = 255;
    private static final long WARN_INTERVAL_MS = 10_000L;
    private static final long POLL_TIMEOUT_MS = 200L;

    private final ObjectMapper objectMapper;
    private final DeviceCommandService deviceCommandService;
    private final CommandProperties properties;

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicLong lastDropWarnAt = new AtomicLong(0L);
    private final AtomicLong droppedAckCount = new AtomicLong(0L);

    private ArrayBlockingQueue<CommandAckEvent> queue;
    private Thread worker;

    @PostConstruct
    public void start() {
        int capacity = Math.max(1, properties.getAckQueueCapacity());
        queue = new ArrayBlockingQueue<>(capacity);
        running.set(true);
        worker = new Thread(this::consumeLoop, "command-ack-consumer");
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

    public void onAck(String topicDeviceId, String payload) {
        if (topicDeviceId == null || topicDeviceId.isBlank() || payload == null) {
            log.warn("丢弃无效控制指令 ACK topicDeviceId={}", topicDeviceId);
            return;
        }
        CommandAckMessage message;
        try {
            message = objectMapper.readValue(payload, CommandAckMessage.class);
        } catch (Exception e) {
            log.warn("控制指令 ACK 解析失败 deviceId={}: {}", topicDeviceId, e.toString());
            return;
        }
        if (message == null || message.deviceId() == null
                || !topicDeviceId.equals(message.deviceId().trim())) {
            log.warn("丢弃设备编号不匹配的控制指令 ACK topicDeviceId={} payloadDeviceId={}",
                    topicDeviceId, message == null ? null : message.deviceId());
            return;
        }
        String commandId = message.commandId() == null ? "" : message.commandId().trim();
        if (commandId.isEmpty() || commandId.length() > MAX_COMMAND_ID_LENGTH) {
            log.warn("丢弃缺少有效 commandId 的控制指令 ACK deviceId={}", topicDeviceId);
            return;
        }
        String status = message.status() == null ? "" : message.status().trim().toUpperCase(Locale.ROOT);
        if (!ACK_STATUSES.contains(status)) {
            log.warn("丢弃非法控制指令 ACK 状态 deviceId={} commandId={} status={}",
                    topicDeviceId, commandId, message.status());
            return;
        }
        if (message.attempt() == null || message.attempt() < 1) {
            log.warn("丢弃缺少有效 attempt 的控制指令 ACK deviceId={} commandId={}", topicDeviceId, commandId);
            return;
        }
        if (message.timestamp() == null || message.timestamp() <= 0) {
            log.warn("丢弃缺少有效时间戳的控制指令 ACK deviceId={} commandId={}", topicDeviceId, commandId);
            return;
        }

        String errorCode = normalizeText(message.errorCode(), MAX_ERROR_CODE_LENGTH);
        String errorMessage = normalizeText(message.errorMessage(), MAX_ERROR_MESSAGE_LENGTH);
        boolean retryable = "FAILED".equals(status) && Boolean.TRUE.equals(message.retryable());
        if ("SUCCESS".equals(status)) {
            errorCode = null;
            errorMessage = null;
        }
        String collectorId = message.collectorId() == null ? null : message.collectorId().trim();

        CommandAckEvent event = new CommandAckEvent(
                commandId,
                topicDeviceId,
                status,
                errorCode,
                errorMessage,
                retryable,
                message.attempt(),
                collectorId,
                nowMillis()
        );
        ArrayBlockingQueue<CommandAckEvent> target = queue;
        if (target == null || !target.offer(event)) {
            long dropped = droppedAckCount.incrementAndGet();
            warnDrop("ACK 队列已满，丢弃 commandId=" + commandId + " 累计丢弃=" + dropped);
        }
    }

    /** 累计因队列满而丢弃的 ACK 数，供监控/诊断读取。 */
    public long getDroppedAckCount() {
        return droppedAckCount.get();
    }

    private void consumeLoop() {
        while (running.get()) {
            try {
                CommandAckEvent event = queue.poll(POLL_TIMEOUT_MS, TimeUnit.MILLISECONDS);
                if (event == null) {
                    continue;
                }
                try {
                    deviceCommandService.applyAck(event);
                } catch (Exception e) {
                    log.warn("处理控制指令 ACK 失败 commandId={}: {}", event.commandId(), e.toString());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                log.warn("控制指令 ACK 消费线程异常: {}", e.toString());
            }
        }
    }

    private String normalizeText(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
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
}
