package org.lhy.modbusdriver;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.Test;
import org.lhy.modbusdriver.collector.CommandHandler;
import org.lhy.modbusdriver.collector.MqttGateway;
import org.lhy.modbusdriver.config.CollectorProperties;
import org.lhy.modbusdriver.config.MqttProperties;
import org.lhy.modbusdriver.dto.command.CommandAck;
import org.lhy.modbusdriver.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class MqttGatewayIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private Environment environment;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void publishesRetainedOnlineHeartbeatsAndGracefulShutdown() throws Exception {
        String brokerUrl = environment.getProperty("iot.mqtt.broker-url");
        assertThat(brokerUrl).isNotBlank();
        String suffix = shortId();
        String collectorId = "gw-it-" + suffix;
        String deviceId = "gw-dev-" + suffix;

        MqttProperties mqttProperties = new MqttProperties();
        mqttProperties.setBrokerUrl(brokerUrl);
        mqttProperties.setClientId("gw-it-client-" + suffix);
        mqttProperties.setQos(1);
        CollectorProperties collectorProperties = new CollectorProperties();
        collectorProperties.setId(collectorId);

        MqttGateway gateway = new MqttGateway(mqttProperties, collectorProperties, objectMapper);
        gateway.init();

        BlockingQueue<String> statusMessages = new LinkedBlockingQueue<>();
        BlockingQueue<String> heartbeatMessages = new LinkedBlockingQueue<>();
        MqttClient observer = new MqttClient(brokerUrl, "gw-it-obs-" + suffix, new MemoryPersistence());
        MqttConnectOptions observerOptions = new MqttConnectOptions();
        observerOptions.setCleanSession(true);
        try {
            observer.connect(observerOptions);
            observer.subscribe(gateway.getCollectorStatusTopic(), 1,
                    (topic, message) -> statusMessages.offer(
                            new String(message.getPayload(), StandardCharsets.UTF_8)));
            observer.subscribe("device/" + deviceId + "/heartbeat", 1,
                    (topic, message) -> heartbeatMessages.offer(
                            new String(message.getPayload(), StandardCharsets.UTF_8)));

            gateway.connect();
            long statusEpoch = gateway.getStatusEpochMs();
            JsonNode online = awaitJson(statusMessages);
            assertThat(online.get("collectorId").asText()).isEqualTo(collectorId);
            assertThat(online.get("status").asText()).isEqualTo("ONLINE");
            assertThat(online.get("reason").asText()).isEqualTo("CONNECTED");
            assertThat(online.get("timestamp").asLong()).isEqualTo(statusEpoch);

            gateway.publishHeartbeat(deviceId, true, 123456L);
            JsonNode heartbeat = awaitJson(heartbeatMessages);
            assertThat(heartbeat.get("deviceId").asText()).isEqualTo(deviceId);
            assertThat(heartbeat.get("collectorId").asText()).isEqualTo(collectorId);
            assertThat(heartbeat.get("modbusReachable").asBoolean()).isTrue();
            assertThat(heartbeat.get("lastCollectSuccessAt").asLong()).isEqualTo(123456L);
            assertThat(heartbeat.get("timestamp").asLong()).isPositive();

            gateway.publishHeartbeat(deviceId, false, null);
            JsonNode unreachable = awaitJson(heartbeatMessages);
            assertThat(unreachable.get("modbusReachable").asBoolean()).isFalse();
            assertThat(unreachable.has("lastCollectSuccessAt")).isTrue();
            assertThat(unreachable.get("lastCollectSuccessAt").isNull()).isTrue();

            gateway.close();
            JsonNode shutdown = awaitJson(statusMessages);
            assertThat(shutdown.get("collectorId").asText()).isEqualTo(collectorId);
            assertThat(shutdown.get("status").asText()).isEqualTo("OFFLINE");
            assertThat(shutdown.get("reason").asText()).isEqualTo("SHUTDOWN");
            assertThat(shutdown.get("timestamp").asLong()).isGreaterThanOrEqualTo(statusEpoch);

            JsonNode retained = awaitRetainedStatus(brokerUrl, collectorId);
            assertThat(retained.get("collectorId").asText()).isEqualTo(collectorId);
            assertThat(retained.get("status").asText()).isEqualTo("OFFLINE");
            assertThat(retained.get("reason").asText()).isEqualTo("SHUTDOWN");
        } finally {
            gateway.close();
            try {
                if (observer.isConnected()) {
                    observer.disconnect();
                }
            } catch (Exception ignored) {
                // 忽略清理异常
            }
            observer.close();
        }
    }

    @Test
    void publishesDataPayloadWithEventTime() throws Exception {
        String brokerUrl = environment.getProperty("iot.mqtt.broker-url");
        String suffix = shortId();
        String collectorId = "gw-data-it-" + suffix;
        String deviceId = "gw-data-dev-" + suffix;
        long collectedAtMs = 1_700_000_000_123L;

        MqttProperties mqttProperties = new MqttProperties();
        mqttProperties.setBrokerUrl(brokerUrl);
        mqttProperties.setClientId("gw-data-it-client-" + suffix);
        mqttProperties.setQos(1);
        CollectorProperties collectorProperties = new CollectorProperties();
        collectorProperties.setId(collectorId);

        MqttGateway gateway = new MqttGateway(mqttProperties, collectorProperties, objectMapper);
        gateway.init();

        BlockingQueue<String> dataMessages = new LinkedBlockingQueue<>();
        MqttClient observer = new MqttClient(brokerUrl, "gw-data-it-obs-" + suffix, new MemoryPersistence());
        MqttConnectOptions observerOptions = new MqttConnectOptions();
        observerOptions.setCleanSession(true);
        try {
            observer.connect(observerOptions);
            observer.subscribe("device/" + deviceId + "/data", 1,
                    (topic, message) -> dataMessages.offer(
                            new String(message.getPayload(), StandardCharsets.UTF_8)));
            gateway.connect();

            gateway.publishData(deviceId, "value", 42.5, collectedAtMs);
            JsonNode data = awaitJson(dataMessages);
            assertThat(data.get("deviceId").asText()).isEqualTo(deviceId);
            assertThat(data.get("pointKey").asText()).isEqualTo("value");
            assertThat(data.get("value").asDouble()).isEqualTo(42.5);
            assertThat(data.get("eventTime").asText())
                    .isEqualTo(java.time.Instant.ofEpochMilli(collectedAtMs).toString());
        } finally {
            gateway.close();
            try {
                if (observer.isConnected()) {
                    observer.disconnect();
                }
            } catch (Exception ignored) {
                // 忽略清理异常
            }
            observer.close();
        }
    }

    @Test
    void dispatchesCommandsOnHandlerThreadAndPublishesAck() throws Exception {
        String brokerUrl = environment.getProperty("iot.mqtt.broker-url");
        String suffix = shortId();
        String collectorId = "gw-cmd-it-" + suffix;
        String deviceId = "gw-cmd-dev-" + suffix;
        String commandId = "cmd-" + suffix;

        MqttProperties mqttProperties = new MqttProperties();
        mqttProperties.setBrokerUrl(brokerUrl);
        mqttProperties.setClientId("gw-cmd-it-client-" + suffix);
        mqttProperties.setQos(1);
        CollectorProperties collectorProperties = new CollectorProperties();
        collectorProperties.setId(collectorId);

        MqttGateway gateway = new MqttGateway(mqttProperties, collectorProperties, objectMapper);
        AtomicReference<String> handledThread = new AtomicReference<>();
        CommandHandler commandHandler = mock(CommandHandler.class);
        doAnswer(invocation -> {
            String handledDeviceId = invocation.getArgument(0);
            handledThread.set(Thread.currentThread().getName());
            gateway.publishCommandAck(CommandAck.success(commandId, handledDeviceId, 1));
            return null;
        }).when(commandHandler).handle(eq(deviceId), anyString());
        gateway.setCommandHandler(commandHandler);
        gateway.init();

        BlockingQueue<String> ackMessages = new LinkedBlockingQueue<>();
        MqttClient observer = new MqttClient(brokerUrl, "gw-cmd-it-obs-" + suffix, new MemoryPersistence());
        MqttClient publisher = new MqttClient(brokerUrl, "gw-cmd-it-pub-" + suffix, new MemoryPersistence());
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(true);
        try {
            observer.connect(options);
            observer.subscribe("device/" + deviceId + "/cmd/ack", 1,
                    (topic, message) -> ackMessages.offer(
                            new String(message.getPayload(), StandardCharsets.UTF_8)));
            publisher.connect(options);

            gateway.connect();

            byte[] commandPayload = objectMapper.writeValueAsBytes(Map.of(
                    "commandId", commandId,
                    "pointKey", "p1",
                    "value", 1,
                    "attempt", 1,
                    "issuedAt", System.currentTimeMillis(),
                    "expiresAt", System.currentTimeMillis() + 60000));
            publisher.publish("device/" + deviceId + "/cmd", commandPayload, 1, false);

            JsonNode ack = null;
            long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
            while (System.nanoTime() < deadline) {
                long remainingMs = Math.max(1L, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()));
                String payload = ackMessages.poll(remainingMs, TimeUnit.MILLISECONDS);
                if (payload == null) {
                    break;
                }
                JsonNode candidate = objectMapper.readTree(payload);
                if (commandId.equals(candidate.path("commandId").asText())
                        && collectorId.equals(candidate.path("collectorId").asText())) {
                    ack = candidate;
                    break;
                }
            }
            assertThat(ack).as("等待测试采集器 ACK 超时").isNotNull();
            assertThat(handledThread.get()).isEqualTo("command-handler");
            assertThat(ack.get("commandId").asText()).isEqualTo(commandId);
            assertThat(ack.get("deviceId").asText()).isEqualTo(deviceId);
            assertThat(ack.get("status").asText()).isEqualTo("SUCCESS");
            assertThat(ack.has("errorCode")).isTrue();
            assertThat(ack.get("errorCode").isNull()).isTrue();
            assertThat(ack.get("errorMessage").isNull()).isTrue();
            assertThat(ack.get("retryable").asBoolean()).isFalse();
            assertThat(ack.get("attempt").asInt()).isEqualTo(1);
            assertThat(ack.get("collectorId").asText()).isEqualTo(collectorId);
            assertThat(ack.get("timestamp").asLong()).isPositive();
            verify(commandHandler).handle(eq(deviceId), anyString());
        } finally {
            gateway.close();
            for (MqttClient client : new MqttClient[]{observer, publisher}) {
                try {
                    if (client.isConnected()) {
                        client.disconnect();
                    }
                } catch (Exception ignored) {
                    // 忽略清理异常
                }
                client.close();
            }
        }
    }

    private JsonNode awaitRetainedStatus(String brokerUrl, String collectorId) throws Exception {
        MqttClient fresh = new MqttClient(brokerUrl, "gw-it-ret-" + shortId(), new MemoryPersistence());
        BlockingQueue<String> queue = new LinkedBlockingQueue<>();
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(true);
        try {
            fresh.connect(options);
            fresh.subscribe("collector/" + collectorId + "/status", 1,
                    (topic, message) -> queue.offer(new String(message.getPayload(), StandardCharsets.UTF_8)));
            return awaitJson(queue);
        } finally {
            try {
                if (fresh.isConnected()) {
                    fresh.disconnect();
                }
            } catch (Exception ignored) {
                // 忽略清理异常
            }
            fresh.close();
        }
    }

    private JsonNode awaitJson(BlockingQueue<String> queue) throws Exception {
        String payload = queue.poll(Duration.ofSeconds(5).toMillis(), TimeUnit.MILLISECONDS);
        assertThat(payload).as("等待 MQTT 消息超时").isNotNull();
        return objectMapper.readTree(payload);
    }

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
