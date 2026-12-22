package org.lhy.modbusdriver.collector;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.lhy.modbusdriver.config.CollectorProperties;
import org.lhy.modbusdriver.config.MqttProperties;
import org.lhy.modbusdriver.dto.command.CommandAck;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
public class MqttGateway {

    private static final String COMMAND_TOPIC = "device/+/cmd";
    private static final int COMMAND_QUEUE_CAPACITY = 100;
    private static final long PUBLISH_WARN_INTERVAL_MS = 10000;
    private static final long STATUS_PUBLISH_TIMEOUT_MS = 3000;
    private static final Pattern COLLECTOR_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]+$");

    private final MqttProperties mqttProperties;
    private final CollectorProperties collectorProperties;
    private final ObjectMapper objectMapper;

    @Setter
    private volatile CommandHandler commandHandler;
    private volatile MqttClient client;
    private volatile boolean closed;
    private volatile long lastPublishWarnAt;
    private volatile String collectorId;
    private volatile String collectorStatusTopic;
    private volatile long statusEpochMs;
    private volatile ExecutorService statusExecutor;
    private volatile ExecutorService commandExecutor;

    @PostConstruct
    public void init() {
        ensureInitialized();
    }

    private synchronized void ensureInitialized() {
        if (collectorId != null) {
            return;
        }
        String raw = collectorProperties.getId();
        String id = raw == null ? "" : raw.trim();
        if (!COLLECTOR_ID_PATTERN.matcher(id).matches()) {
            throw new IllegalStateException(
                    "iot.collector.id 必须非空且匹配 ^[A-Za-z0-9_-]+$，当前值: " + raw);
        }
        collectorId = id;
        collectorStatusTopic = "collector/" + id + "/status";
        statusEpochMs = System.currentTimeMillis();
    }

    public String getCollectorId() {
        ensureInitialized();
        return collectorId;
    }

    public String getCollectorStatusTopic() {
        ensureInitialized();
        return collectorStatusTopic;
    }

    public long getStatusEpochMs() {
        ensureInitialized();
        return statusEpochMs;
    }

    public void connect() throws MqttException {
        ensureInitialized();
        closed = false;

        int maxAttempts = Math.max(1, mqttProperties.getConnectAttempts());
        long baseDelayMs = Math.max(0L, mqttProperties.getConnectRetryBaseDelayMs());
        long maxDelayMs = Math.max(baseDelayMs, mqttProperties.getConnectRetryMaxDelayMs());

        MqttException lastFailure = null;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            if (closed) {
                break;
            }
            try {
                connectOnce();
                if (attempt > 1) {
                    log.info("MQTT 首次连接重试成功 broker={} collectorId={} attempt={}/{}",
                            mqttProperties.getBrokerUrl(), collectorId, attempt, maxAttempts);
                }
                return;
            } catch (MqttException e) {
                lastFailure = e;
                if (closed || attempt >= maxAttempts) {
                    break;
                }
                long delayMs = retryDelayMs(baseDelayMs, maxDelayMs, attempt);
                log.warn("MQTT 首次连接失败，准备重试 {}/{}：broker={} delay={}ms reason={}",
                        attempt, maxAttempts, mqttProperties.getBrokerUrl(), delayMs, e.getMessage());
                if (!sleepBeforeRetry(delayMs)) {
                    break;
                }
            }
        }
        if (lastFailure != null) {
            throw lastFailure;
        }
    }

    void connectOnce() throws MqttException {
        MqttClient newClient = new MqttClient(
                mqttProperties.getBrokerUrl(),
                mqttProperties.getClientId(),
                new MemoryPersistence()
        );
        client = newClient;
        statusExecutor = Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "collector-status-publisher");
            thread.setDaemon(true);
            return thread;
        });
        commandExecutor = new ThreadPoolExecutor(
                1, 1, 0L, TimeUnit.MILLISECONDS,
                new ArrayBlockingQueue<>(COMMAND_QUEUE_CAPACITY),
                r -> {
                    Thread thread = new Thread(r, "command-handler");
                    thread.setDaemon(true);
                    return thread;
                },
                new ThreadPoolExecutor.AbortPolicy()
        );

        MqttConnectOptions options = buildConnectOptions();
        newClient.setCallback(new MqttCallbackExtended() {
            @Override
            public void connectComplete(boolean reconnect, String serverURI) {
                if (closed) {
                    return;
                }
                if (reconnect) {
                    log.info("MQTT 重连成功 broker={} collectorId={}", serverURI, collectorId);
                    subscribeCommands();
                    submitStatusPublish("ONLINE", "CONNECTED", statusEpochMs);
                }
            }

            @Override
            public void connectionLost(Throwable cause) {
                if (!closed) {
                    log.warn("MQTT 连接断开: {}", cause == null ? "unknown" : cause.getMessage());
                }
            }

            @Override
            public void messageArrived(String topic, MqttMessage message) {
                onCommand(topic, message);
            }

            @Override
            public void deliveryComplete(IMqttDeliveryToken token) {
            }
        });

        try {
            newClient.connect(options);
            log.info("MQTT 已连接 broker={} collectorId={}", mqttProperties.getBrokerUrl(), collectorId);
            subscribeCommands();
            publishCollectorStatusSafely(newClient, "ONLINE", "CONNECTED", statusEpochMs);
        } catch (MqttException e) {
            shutdownStatusExecutor();
            shutdownCommandExecutor();
            closeClientQuietly(newClient);
            if (client == newClient) {
                client = null;
            }
            throw e;
        }
    }

    private void closeClientQuietly(MqttClient target) {
        try {
            target.close();
        } catch (Exception e) {
            log.debug("关闭失败的 MQTT 客户端时忽略异常: {}", e.toString());
        }
    }

    long retryDelayMs(long baseDelayMs, long maxDelayMs, int failedAttempt) {
        long delay = baseDelayMs;
        for (int i = 1; i < failedAttempt && delay < maxDelayMs; i++) {
            delay = Math.min(maxDelayMs, delay * 2);
        }
        return delay;
    }

    private boolean sleepBeforeRetry(long delayMs) {
        if (delayMs <= 0) {
            return true;
        }
        try {
            Thread.sleep(delayMs);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("MQTT 连接重试等待被中断，停止重试");
            return false;
        }
    }

    MqttConnectOptions buildConnectOptions() {
        ensureInitialized();
        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        options.setConnectionTimeout(5);
        options.setKeepAliveInterval(30);
        byte[] willPayload = buildStatusPayload("OFFLINE", "LWT", statusEpochMs);
        options.setWill(collectorStatusTopic, willPayload, mqttProperties.getQos(), true);
        return options;
    }

    public void publishData(String deviceId, String pointKey, double value, long collectedAtMs) {
        MqttClient current = client;
        if (closed || current == null || !current.isConnected()) {
            long now = System.currentTimeMillis();
            if (now - lastPublishWarnAt >= PUBLISH_WARN_INTERVAL_MS) {
                lastPublishWarnAt = now;
                log.warn("MQTT 未连接，暂不发布数据 device={} point={}", deviceId, pointKey);
            }
            return;
        }

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("deviceId", deviceId);
            payload.put("pointKey", pointKey);
            payload.put("value", value);
            payload.put("eventTime", Instant.ofEpochMilli(collectedAtMs).toString());
            byte[] bytes = objectMapper.writeValueAsBytes(payload);
            String topic = "device/" + deviceId + "/data";
            current.publish(topic, bytes, mqttProperties.getQos(), false);
            log.debug("已上报数据 topic={} payload={}", topic, new String(bytes, StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.warn("MQTT 数据发布失败 device={} point={}: {}", deviceId, pointKey, e.toString());
        }
    }

    public void publishHeartbeat(String deviceId, boolean modbusReachable, Long lastCollectSuccessAt) {
        ensureInitialized();
        MqttClient current = client;
        if (closed || current == null || !current.isConnected()) {
            long now = System.currentTimeMillis();
            if (now - lastPublishWarnAt >= PUBLISH_WARN_INTERVAL_MS) {
                lastPublishWarnAt = now;
                log.warn("MQTT 未连接，暂不发布心跳 device={}", deviceId);
            }
            return;
        }

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("deviceId", deviceId);
            payload.put("collectorId", collectorId);
            payload.put("timestamp", System.currentTimeMillis());
            payload.put("modbusReachable", modbusReachable);
            payload.put("lastCollectSuccessAt", lastCollectSuccessAt);
            byte[] bytes = objectMapper.writeValueAsBytes(payload);
            String topic = "device/" + deviceId + "/heartbeat";
            current.publish(topic, bytes, mqttProperties.getQos(), false);
            log.debug("已发布心跳 topic={} payload={}", topic, new String(bytes, StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.warn("MQTT 心跳发布失败 device={}: {}", deviceId, e.toString());
        }
    }

    public void publishCommandAck(CommandAck ack) {
        ensureInitialized();
        if (ack == null || ack.deviceId() == null || ack.deviceId().isBlank()) {
            return;
        }
        MqttClient current = client;
        if (closed || current == null || !current.isConnected()) {
            long now = System.currentTimeMillis();
            if (now - lastPublishWarnAt >= PUBLISH_WARN_INTERVAL_MS) {
                lastPublishWarnAt = now;
                log.warn("MQTT 未连接，暂不发布控制指令 ACK device={} commandId={}",
                        ack.deviceId(), ack.commandId());
            }
            return;
        }

        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("commandId", ack.commandId());
            payload.put("deviceId", ack.deviceId());
            payload.put("status", ack.status());
            payload.put("errorCode", ack.errorCode());
            payload.put("errorMessage", ack.errorMessage());
            payload.put("retryable", ack.retryable());
            payload.put("attempt", ack.attempt());
            payload.put("collectorId", collectorId);
            payload.put("timestamp", System.currentTimeMillis());
            byte[] bytes = objectMapper.writeValueAsBytes(payload);
            String topic = "device/" + ack.deviceId() + "/cmd/ack";
            current.publish(topic, bytes, mqttProperties.getQos(), false);
            log.info("已发布控制指令 ACK topic={} commandId={} status={} attempt={} errorCode={}",
                    topic, ack.commandId(), ack.status(), ack.attempt(), ack.errorCode());
        } catch (Exception e) {
            log.warn("MQTT 控制指令 ACK 发布失败 device={} commandId={}: {}",
                    ack.deviceId(), ack.commandId(), e.toString());
        }
    }

    public void close() {
        shutdownCommandExecutor();
        closed = true;
        shutdownStatusExecutor();
        MqttClient current = client;
        client = null;
        if (current == null) {
            return;
        }
        try {
            if (current.isConnected()) {
                publishCollectorStatusSafely(current, "OFFLINE", "SHUTDOWN", System.currentTimeMillis());
                current.disconnect();
            }
        } catch (MqttException e) {
            log.warn("断开 MQTT 连接失败", e);
        }
        try {
            current.close();
            log.info("MQTT 连接已关闭");
        } catch (MqttException e) {
            log.warn("关闭 MQTT 连接失败", e);
        }
    }

    private void submitStatusPublish(String status, String reason, long timestamp) {
        MqttClient current = client;
        ExecutorService executor = statusExecutor;
        if (closed || current == null || executor == null) {
            return;
        }
        try {
            executor.submit(() -> {
                if (closed) {
                    return;
                }
                publishCollectorStatusSafely(current, status, reason, timestamp);
            });
        } catch (RejectedExecutionException e) {
            log.debug("采集器状态发布线程池已关闭，忽略状态 status={}", status);
        }
    }

    private void publishCollectorStatusSafely(MqttClient current, String status, String reason, long timestamp) {
        try {
            byte[] bytes = buildStatusPayload(status, reason, timestamp);
            MqttMessage message = new MqttMessage(bytes);
            message.setQos(mqttProperties.getQos());
            message.setRetained(true);
            MqttDeliveryToken token = current.getTopic(collectorStatusTopic).publish(message);
            token.waitForCompletion(STATUS_PUBLISH_TIMEOUT_MS);
            log.info("采集器状态已发布 collectorId={} status={} reason={} timestamp={}",
                    collectorId, status, reason, timestamp);
        } catch (Exception e) {
            log.warn("采集器状态发布失败 collectorId={} status={} reason={}: {}",
                    collectorId, status, reason, e.toString());
        }
    }

    private byte[] buildStatusPayload(String status, String reason, long timestamp) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("collectorId", collectorId);
        payload.put("status", status);
        payload.put("reason", reason);
        payload.put("timestamp", timestamp);
        try {
            return objectMapper.writeValueAsBytes(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("序列化采集器状态失败", e);
        }
    }

    private void shutdownCommandExecutor() {
        ExecutorService executor = commandExecutor;
        commandExecutor = null;
        if (executor == null) {
            return;
        }
        executor.shutdown();
        try {
            long timeoutMs = Math.max(1L, collectorProperties.getShutdownJoinTimeoutMs());
            if (!executor.awaitTermination(timeoutMs, TimeUnit.MILLISECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private void shutdownStatusExecutor() {
        ExecutorService executor = statusExecutor;
        statusExecutor = null;
        if (executor == null) {
            return;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(2, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    private void subscribeCommands() {
        MqttClient current = client;
        if (current == null || !current.isConnected()) {
            return;
        }
        try {
            current.subscribe(COMMAND_TOPIC, mqttProperties.getQos());
            log.info("已订阅控制主题 {}", COMMAND_TOPIC);
        } catch (MqttException e) {
            log.warn("订阅控制主题失败: {}", e.toString());
        }
    }

    private void onCommand(String topic, MqttMessage message) {
        if (closed || commandHandler == null) {
            return;
        }
        String[] parts = topic.split("/");
        if (parts.length != 3 || !"device".equals(parts[0]) || !"cmd".equals(parts[2])) {
            log.warn("忽略未知控制主题 {}", topic);
            return;
        }
        String deviceId = parts[1];
        String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
        log.info("收到控制指令 topic={} payload={}", topic, payload);
        ExecutorService executor = commandExecutor;
        if (executor == null) {
            log.warn("控制指令执行器未就绪，丢弃指令 device={}", deviceId);
            return;
        }
        try {
            executor.execute(() -> {
                if (closed) {
                    return;
                }
                try {
                    commandHandler.handle(deviceId, payload);
                } catch (Exception e) {
                    log.error("处理控制指令失败 topic={}: {}", topic, e.toString());
                }
            });
        } catch (RejectedExecutionException e) {
            log.warn("控制指令执行队列已满或已关闭，丢弃指令 device={} topic={}", deviceId, topic);
        }
    }
}
