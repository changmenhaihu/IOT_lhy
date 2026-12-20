package org.lhy.iotplatform.command;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.lhy.iotplatform.config.MqttProperties;
import org.lhy.iotplatform.dto.command.CommandMessage;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class CommandPublisher {

    private final MqttProperties mqttProperties;
    private final ObjectMapper objectMapper;

    private MqttClient client;

    @PostConstruct
    public void init() {
        log.info("初始化 MQTT 控制指令发布端...");
        try {
            String clientId = mqttProperties.getPublisherClientIdPrefix() + System.currentTimeMillis();
            client = new MqttClient(mqttProperties.getBrokerUrl(), clientId, new MemoryPersistence());
            MqttConnectOptions options = new MqttConnectOptions();
            options.setAutomaticReconnect(true);
            client.connect(options);
            log.info("MQTT 发布端连接成功 broker={}", mqttProperties.getBrokerUrl());
        } catch (Exception e) {
            log.error("MQTT 发布端连接失败", e);
        }
    }

    public boolean isConnected() {
        MqttClient current = client;
        return current != null && current.isConnected();
    }

    public void publish(String deviceId, CommandMessage message) throws Exception {
        MqttClient current = client;
        if (current == null || !current.isConnected()) {
            throw new IllegalStateException("MQTT 控制发布端未连接");
        }
        String topic = "device/" + deviceId + "/cmd";
        byte[] bytes = objectMapper.writeValueAsBytes(message);
        current.publish(topic, bytes, mqttProperties.getQos(), false);
        log.info("控制指令下发 device={} point={} commandId={} attempt={} value={} topic={}",
                deviceId, message.pointKey(), message.commandId(), message.attempt(), message.value(), topic);
    }

    @PreDestroy
    public void shutdown() {
        MqttClient current = client;
        client = null;
        if (current == null) {
            return;
        }
        try {
            if (current.isConnected()) {
                current.disconnect();
            }
            log.info("MQTT 发布端已断开");
        } catch (MqttException e) {
            log.warn("MQTT 发布端断开失败", e);
        } finally {
            try {
                current.close();
            } catch (MqttException e) {
                log.warn("MQTT 发布端关闭失败", e);
            }
        }
    }
}
