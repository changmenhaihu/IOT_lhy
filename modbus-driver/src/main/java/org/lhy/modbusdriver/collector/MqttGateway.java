package org.lhy.modbusdriver.collector;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.IMqttDeliveryToken;
import org.eclipse.paho.client.mqttv3.MqttCallbackExtended;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.lhy.modbusdriver.config.MqttProperties;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@Component
@RequiredArgsConstructor
public class MqttGateway {

    private static final String COMMAND_TOPIC = "device/+/cmd";
    private static final long PUBLISH_WARN_INTERVAL_MS = 10000;

    private final MqttProperties mqttProperties;
    private final ObjectMapper objectMapper;

    private volatile CommandHandler commandHandler;
    private volatile MqttClient client;
    private volatile boolean closed;
    private volatile long lastPublishWarnAt;

    public void setCommandHandler(CommandHandler commandHandler) {
        this.commandHandler = commandHandler;
    }

    public void connect() throws MqttException {
        closed = false;
        client = new MqttClient(
                mqttProperties.getBrokerUrl(),
                mqttProperties.getClientId(),
                new MemoryPersistence()
        );

        MqttConnectOptions options = new MqttConnectOptions();
        options.setAutomaticReconnect(true);
        options.setConnectionTimeout(5);
        options.setKeepAliveInterval(30);

        client.setCallback(new MqttCallbackExtended() {
            @Override
            public void connectComplete(boolean reconnect, String serverURI) {
                if (closed) {
                    return;
                }
                if (reconnect) {
                    log.info("MQTT 重连成功 broker={}", serverURI);
                    subscribeCommands();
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

        client.connect(options);
        log.info("MQTT 已连接 broker={}", mqttProperties.getBrokerUrl());
        subscribeCommands();
    }

    public void publishData(String deviceId, String pointKey, double value) {
        MqttClient current = client;
        if (current == null || !current.isConnected()) {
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
            byte[] bytes = objectMapper.writeValueAsBytes(payload);
            String topic = "device/" + deviceId + "/data";
            current.publish(topic, bytes, mqttProperties.getQos(), false);
            log.debug("已上报数据 topic={} payload={}", topic, new String(bytes, StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.warn("MQTT 数据发布失败 device={} point={}: {}", deviceId, pointKey, e.toString());
        }
    }

    public void close() {
        closed = true;
        MqttClient current = client;
        client = null;
        if (current == null) {
            return;
        }
        try {
            if (current.isConnected()) {
                current.disconnect();
            }
        } catch (MqttException e) {
            log.warn("断开 MQTT 连接失败", e);
        } finally {
            try {
                current.close();
                log.info("MQTT 连接已关闭");
            } catch (MqttException e) {
                log.warn("关闭 MQTT 连接失败", e);
            }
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
        String payload = new String(message.getPayload(), StandardCharsets.UTF_8);
        log.info("收到控制指令 topic={} payload={}", topic, payload);
        try {
            commandHandler.handle(parts[1], payload);
        } catch (Exception e) {
            log.error("处理控制指令失败 topic={}: {}", topic, e.toString());
        }
    }
}
