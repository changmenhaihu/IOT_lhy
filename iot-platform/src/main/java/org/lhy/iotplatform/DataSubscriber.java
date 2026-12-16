package org.lhy.iotplatform;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.lhy.iotplatform.config.MqttProperties;
import org.lhy.iotplatform.service.DeviceDataService;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;

@Slf4j
@RequiredArgsConstructor
@Component
public class DataSubscriber implements CommandLineRunner {

    private static final String LEGACY_DATA_TOPIC = "device/sim-01/data";

    private final DeviceDataService deviceDataService;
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
    }

    static String extractDeviceId(String topic) {
        String prefix = "device/";
        String suffix = "/data";
        if (topic == null || !topic.startsWith(prefix) || !topic.endsWith(suffix)) {
            return null;
        }
        int start = prefix.length();
        int end = topic.length() - suffix.length();
        if (end <= start) {
            return null;
        }
        String deviceId = topic.substring(start, end);
        return deviceId.isBlank() || deviceId.contains("/") ? null : deviceId;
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
