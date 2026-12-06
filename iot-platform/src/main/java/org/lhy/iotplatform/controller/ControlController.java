package org.lhy.iotplatform.controller;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.lhy.iotplatform.config.MqttProperties;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;

@Slf4j
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ControlController {

    private final MqttProperties mqttProperties;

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

    @PostMapping("/control")
    public String sendCommand(@RequestParam int value) {
        log.info("收到控制请求 value={}", value);

        if (client == null || !client.isConnected()) {
            return "发送失败：MQTT 客户端未连接！请检查启动日志。";
        }

        try {
            byte[] payload = String.valueOf(value).getBytes(StandardCharsets.UTF_8);
            client.publish(mqttProperties.getCommandTopic(), payload, mqttProperties.getQos(), false);
            log.info("控制指令下发成功 topic={} value={}", mqttProperties.getCommandTopic(), value);
            return "发送指令成功: " + value;
        } catch (Exception e) {
            log.error("控制指令下发失败 value={}", value, e);
            return "发送失败: " + e.getMessage();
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
            log.info("MQTT 发布端已断开");
        } catch (MqttException e) {
            log.warn("MQTT 发布端断开失败", e);
        } finally {
            try {
                client.close();
            } catch (MqttException e) {
                log.warn("MQTT 发布端关闭失败", e);
            }
        }
    }
}
