package org.lhy.modbusdriver;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.Test;
import org.lhy.modbusdriver.collector.MqttGateway;
import org.lhy.modbusdriver.collector.TaskRegistry;
import org.lhy.modbusdriver.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class ModbusDriverApplicationTests extends AbstractIntegrationTest {

    @Autowired
    private Environment environment;

    @Autowired
    private TaskRegistry taskRegistry;

    @Autowired
    private MqttGateway mqttGateway;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void contextLoads() {
    }

    @Test
    void testcontainersProvideBrokerAndConfigStub() {
        String brokerUrl = environment.getProperty("iot.mqtt.broker-url");
        assertThat(brokerUrl).isEqualTo("tcp://" + EMQX.getHost() + ":" + EMQX.getMappedPort(1883));
        assertThat(EMQX.getMappedPort(1883)).isNotEqualTo(1883);

        String configUrl = environment.getProperty("iot.collector.config-url");
        assertThat(configUrl).isEqualTo("http://127.0.0.1:" + CONFIG_STUB_PORT + "/api/collector/config");
        assertThat(configUrl).doesNotContain("8080");
        assertThat(CONFIG_REQUEST_COUNT.get()).isGreaterThanOrEqualTo(1);

        assertThat(taskRegistry.findPoint("sim-01", "value")).isNull();
    }

    @Test
    void runtimePublishesRetainedCollectorOnlineStatus() throws Exception {
        assertThat(mqttGateway.getCollectorId()).isEqualTo("test-collector-01");
        String brokerUrl = environment.getProperty("iot.mqtt.broker-url");
        String observerId = "retained-obs-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        MqttClient observer = new MqttClient(brokerUrl, observerId, new MemoryPersistence());
        MqttConnectOptions options = new MqttConnectOptions();
        options.setCleanSession(true);
        BlockingQueue<String> messages = new LinkedBlockingQueue<>();
        try {
            observer.connect(options);
            observer.subscribe("collector/test-collector-01/status", 1,
                    (topic, message) -> messages.offer(
                            new String(message.getPayload(), StandardCharsets.UTF_8)));
            String payload = messages.poll(5, TimeUnit.SECONDS);
            assertThat(payload).as("应收到 retained 的采集器在线状态").isNotNull();
            JsonNode json = objectMapper.readTree(payload);
            assertThat(json.get("collectorId").asText()).isEqualTo("test-collector-01");
            assertThat(json.get("status").asText()).isEqualTo("ONLINE");
            assertThat(json.get("reason").asText()).isEqualTo("CONNECTED");
            assertThat(json.get("timestamp").asLong()).isPositive();
        } finally {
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
}
