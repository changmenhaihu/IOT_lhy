package org.lhy.iotplatform.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttException;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.lhy.iotplatform.annotation.OperateLog;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.audit.AuditModule;
import org.lhy.iotplatform.config.MqttProperties;
import org.lhy.iotplatform.dto.control.PointControlRequest;
import org.lhy.iotplatform.dto.control.PointControlResponse;
import org.lhy.iotplatform.entity.Device;
import org.lhy.iotplatform.entity.DevicePoint;
import org.lhy.iotplatform.exception.ApiException;
import org.lhy.iotplatform.service.DeviceManagementService;
import org.lhy.iotplatform.validation.PointValueValidator;
import org.lhy.iotplatform.validation.TaskCoverageValidator;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/devices/{deviceId}/points/{pointKey}")
@RequiredArgsConstructor
public class ControlController {

    private final MqttProperties mqttProperties;
    private final DeviceManagementService deviceManagementService;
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

    @PostMapping("/control")
    @RequirePerm("control:execute")
    @OperateLog(module = AuditModule.CONTROL, action = "下发控制指令")
    public PointControlResponse sendCommand(@PathVariable String deviceId,
                                            @PathVariable String pointKey,
                                            @Valid @RequestBody PointControlRequest request) {
        Device device = deviceManagementService.getDevice(deviceId);
        if (!Boolean.TRUE.equals(device.getEnabled())) {
            throw ApiException.conflict("设备已禁用: " + deviceId);
        }
        DevicePoint point = deviceManagementService.getPoint(deviceId, pointKey);
        if (!Boolean.TRUE.equals(point.getEnabled())) {
            throw ApiException.conflict("点位已禁用: " + deviceId + "/" + pointKey);
        }
        if (!Boolean.TRUE.equals(point.getWritable())) {
            throw ApiException.conflict("点位不可写: " + deviceId + "/" + pointKey);
        }
        if (!TaskCoverageValidator.isCovered(point, deviceManagementService.listTasks(deviceId))) {
            throw ApiException.conflict("点位未被启用的采集任务覆盖: " + deviceId + "/" + pointKey);
        }
        PointValueValidator.validate(point, request.value());

        MqttClient current = client;
        if (current == null || !current.isConnected()) {
            throw ApiException.serviceUnavailable("MQTT 控制发布端未连接");
        }

        String topic = "device/" + deviceId + "/cmd";
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("pointKey", pointKey);
            payload.put("value", request.value());
            byte[] bytes = objectMapper.writeValueAsBytes(payload);
            current.publish(topic, bytes, mqttProperties.getQos(), false);
            log.info("控制指令下发成功 device={} point={} value={} topic={}",
                    deviceId, pointKey, request.value(), topic);
            return new PointControlResponse(deviceId, pointKey, request.value(), topic);
        } catch (Exception e) {
            log.error("控制指令下发失败 device={} point={} value={} topic={}",
                    deviceId, pointKey, request.value(), topic, e);
            throw ApiException.serviceUnavailable("控制指令发布失败");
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
