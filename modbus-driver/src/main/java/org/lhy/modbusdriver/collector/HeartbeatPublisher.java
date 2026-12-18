package org.lhy.modbusdriver.collector;

import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.modbusdriver.collector.DeviceHealthTracker.DeviceHealth;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

@Slf4j
@Component
@RequiredArgsConstructor
public class HeartbeatPublisher {

    private final MqttGateway mqttGateway;
    private final DeviceHealthTracker healthTracker;

    private final AtomicBoolean running = new AtomicBoolean(true);
    private final Object publishLock = new Object();
    private volatile Set<String> deviceIds = Set.of();

    public void updateDevices(Collection<String> ids) {
        Set<String> next = new LinkedHashSet<>();
        if (ids != null) {
            for (String id : ids) {
                if (id != null && !id.isBlank()) {
                    next.add(id.trim());
                }
            }
        }
        Set<String> snapshot = Set.copyOf(next);
        deviceIds = snapshot;
        healthTracker.retainDevices(snapshot);
    }

    public Set<String> trackedDevices() {
        return deviceIds;
    }

    @Scheduled(fixedDelayString = "${iot.collector.heartbeat-interval-ms:10000}",
            initialDelayString = "${iot.collector.heartbeat-interval-ms:10000}")
    public void scheduledPublish() {
        publishOnce();
    }

    public void publishOnce() {
        if (!running.get()) {
            return;
        }
        synchronized (publishLock) {
            if (!running.get()) {
                return;
            }
            for (String deviceId : deviceIds) {
                DeviceHealth health = healthTracker.snapshot(deviceId);
                mqttGateway.publishHeartbeat(deviceId, health.modbusReachable(), health.lastCollectSuccessAt());
            }
        }
    }

    public void stop() {
        running.set(false);
        synchronized (publishLock) {
            // 等待在途发送完成，返回后不会再发出心跳
        }
    }

    @PreDestroy
    public void destroy() {
        stop();
    }
}
