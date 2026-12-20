package org.lhy.iotplatform;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.lhy.iotplatform.command.CommandAckIngestor;
import org.lhy.iotplatform.config.MqttProperties;
import org.lhy.iotplatform.service.DeviceDataService;
import org.lhy.iotplatform.status.DeviceStatusIngestor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Slf4j
@RequiredArgsConstructor
@Component
public class DataSubscriber implements CommandLineRunner {

    private static final String LEGACY_DATA_TOPIC = "device/sim-01/data";

    private final DeviceDataService deviceDataService;
    private final DeviceStatusIngestor deviceStatusIngestor;
    private final CommandAckIngestor commandAckIngestor;
    private final MqttProperties mqttProperties;

    private MqttClient client;

    @Override
    public void run(String... args) throws Exception {
        client = new MqttClient(
                mqttProperties.getBrokerUrl(),
                mqttProperties.getSubscriberClientId(),
                new MemoryPersistence()
        );

        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        options.setCleanSession(false);

        client.connect(options);
        log.info("MQTT 订阅端已连接 broker={}", mqttProperties.getBrokerUrl());

        unsubscribeLegacyDataTopic();

        String topic = mqttProperties.getDataTopic();
        client.subscribe(topic, mqttProperties.getQos(), (t, message) -> {
            String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
            log.info("收到数据 topic={} payload={}", t, payload);
            deviceDataService.onMessage(extractDeviceId(t), payload);
        });
        log.info("已订阅 {}，等待数据", topic);

        String heartbeatTopic = mqttProperties.getHeartbeatTopic();
        client.subscribe(heartbeatTopic, mqttProperties.getQos(), (t, message) -> {
            try {
                String deviceId = extractHeartbeatDeviceId(t);
                if (deviceId == null) {
                    log.warn("丢弃无法识别的心跳主题 topic={}", t);
                    return;
                }
                if (log.isDebugEnabled()) {
                    log.debug("收到心跳 topic={} payload={}", t,
                            new String(message.getPayload(), StandardCharsets.UTF_8));
                }
                deviceStatusIngestor.onHeartbeat(deviceId,
                        new String(message.getPayload(), StandardCharsets.UTF_8));
            } catch (Exception e) {
                log.warn("处理心跳消息失败 topic={}: {}", t, e.toString());
            }
        });
        log.info("已订阅 {}", heartbeatTopic);

        String collectorStatusTopic = mqttProperties.getCollectorStatusTopic();
        client.subscribe(collectorStatusTopic, mqttProperties.getQos(), (t, message) -> {
            try {
                String collectorId = extractCollectorId(t);
                if (collectorId == null) {
                    log.warn("丢弃无法识别的采集器状态主题 topic={}", t);
                    return;
                }
                String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
                log.info("收到采集器状态 topic={} payload={}", t, payload);
                deviceStatusIngestor.onCollectorStatus(collectorId, payload);
            } catch (Exception e) {
                log.warn("处理采集器状态消息失败 topic={}: {}", t, e.toString());
            }
        });
        log.info("已订阅 {}", collectorStatusTopic);

        String commandAckTopic = mqttProperties.getCommandAckTopic();
        client.subscribe(commandAckTopic, mqttProperties.getQos(), (t, message) -> {
            try {
                String deviceId = extractCommandAckDeviceId(t);
                if (deviceId == null) {
                    log.warn("丢弃无法识别的指令 ACK 主题 topic={}", t);
                    return;
                }
                commandAckIngestor.onAck(deviceId, new String(message.getPayload(), StandardCharsets.UTF_8));
            } catch (Exception e) {
                log.warn("处理指令 ACK 消息失败 topic={}: {}", t, e.toString());
            }
        });
        log.info("已订阅 {}", commandAckTopic);
    }

    static String extractDeviceId(String topic) {
        return extractTopicId(topic, "device/", "/data");
    }

    static String extractHeartbeatDeviceId(String topic) {
        return extractTopicId(topic, "device/", "/heartbeat");
    }

    static String extractCollectorId(String topic) {
        return extractTopicId(topic, "collector/", "/status");
    }

    static String extractCommandAckDeviceId(String topic) {
        return extractTopicId(topic, "device/", "/cmd/ack");
    }

    private static String extractTopicId(String topic, String prefix, String suffix) {
        if (topic == null || !topic.startsWith(prefix) || !topic.endsWith(suffix)) {
            return null;
        }
        int start = prefix.length();
        int end = topic.length() - suffix.length();
        if (end <= start) {
            return null;
        }
        String id = topic.substring(start, end);
        return id.isBlank() || id.contains("/") ? null : id;
    }

    private void unsubscribeLegacyDataTopic() {
        try {
            // 持久会话会保留旧版固定订阅，先清理避免与通配订阅重复投递
            client.unsubscribe(LEGACY_DATA_TOPIC);
        } catch (MqttException e) {
            log.debug("清理旧数据订阅失败 topic={}: {}", LEGACY_DATA_TOPIC, e.toString());
        }
    }

    @PreDestroy
    public void shutdown() {
        if (client == null) {
            return;
        }
        try {
            if (client.isConnected()) {
                client.disconnect();
            }
            log.info("MQTT 订阅端已断开");
        } catch (MqttException e) {
            log.warn("MQTT 订阅端断开失败", e);
        } finally {
            try {
                client.close();
            } catch (MqttException e) {
                log.warn("MQTT 订阅端关闭失败", e);
            }
        }
    }
}
