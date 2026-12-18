package org.lhy.modbusdriver;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.Test;
import org.lhy.modbusdriver.collector.MqttGateway;
import org.lhy.modbusdriver.config.CollectorProperties;
import org.lhy.modbusdriver.config.MqttProperties;
import org.lhy.modbusdriver.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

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
