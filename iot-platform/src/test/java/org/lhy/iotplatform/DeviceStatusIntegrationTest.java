package org.lhy.iotplatform;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.dto.management.DeviceCreateRequest;
import org.lhy.iotplatform.dto.management.DeviceUpdateRequest;
import org.lhy.iotplatform.dto.status.HeartbeatUpdate;
import org.lhy.iotplatform.entity.CollectorStatus;
import org.lhy.iotplatform.entity.Device;
import org.lhy.iotplatform.mapper.CollectorStatusMapper;
import org.lhy.iotplatform.mapper.DeviceMapper;
import org.lhy.iotplatform.service.DeviceManagementService;
import org.lhy.iotplatform.service.DeviceStatusService;
import org.lhy.iotplatform.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class DeviceStatusIntegrationTest extends AbstractIntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private DeviceManagementService deviceManagementService;

    @Autowired
    private DeviceStatusService deviceStatusService;

    @Autowired
    private DeviceMapper deviceMapper;

    @Autowired
    private CollectorStatusMapper collectorStatusMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MockMvc mockMvc;

    private final List<String> createdDeviceIds = new ArrayList<>();
    private final List<String> createdCollectorIds = new ArrayList<>();
    private MqttClient publisher;

    @AfterEach
    void cleanup() throws Exception {
        if (publisher != null) {
            try {
                if (publisher.isConnected()) {
                    publisher.disconnect();
                }
            } catch (Exception ignored) {
                // 忽略清理异常
            }
            try {
                publisher.close();
            } catch (Exception ignored) {
                // 忽略清理异常
            }
            publisher = null;
        }
        for (String deviceId : createdDeviceIds) {
            try {
                deviceManagementService.deleteDevice(deviceId, true);
            } catch (Exception ignored) {
                // 已删除或已清理
            }
        }
        createdDeviceIds.clear();
        for (String collectorId : createdCollectorIds) {
            jdbcTemplate.update("DELETE FROM collector_status WHERE collector_id = ?", collectorId);
        }
        createdCollectorIds.clear();
    }

    @Test
    void heartbeatMarksOnlineTracksReachabilityAndTimesOut() throws Exception {
        String adminToken = login("admin", "admin123");
        String deviceId = createDevice(true);
        String collectorId = newCollectorId();
        long successEpoch = System.currentTimeMillis();

        publishHeartbeat(deviceId, collectorId, true, successEpoch);
        Device online = awaitDevice(deviceId,
                d -> Boolean.TRUE.equals(d.getOnline()) && Boolean.TRUE.equals(d.getReachable()),
                Duration.ofSeconds(3));
        assertThat(online).isNotNull();
        assertThat(online.getOnline()).isTrue();
        assertThat(online.getReachable()).isTrue();
        assertThat(online.getCollectorId()).isEqualTo(collectorId);
        assertThat(online.getOfflineReason()).isNull();
        assertThat(online.getLastHeartbeatAt()).isNotNull();
        assertThat(toEpochMillis(online.getLastCollectSuccessAt())).isEqualTo(successEpoch);

        MvcResult apiResult = mockMvc.perform(get("/api/devices/{deviceId}", deviceId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode envelope = objectMapper.readTree(apiResult.getResponse().getContentAsString(StandardCharsets.UTF_8));
        JsonNode body = envelope.path("code").asInt(-1) == 0 && envelope.has("data")
                ? envelope.get("data") : envelope;
        assertThat(body.get("online").asBoolean()).isTrue();
        assertThat(body.get("reachable").asBoolean()).isTrue();
        assertThat(body.get("collectorId").asText()).isEqualTo(collectorId);
        assertThat(body.get("lastHeartbeatAt").isNull()).isFalse();
        assertThat(body.get("lastCollectSuccessAt").isNull()).isFalse();
        assertThat(body.get("offlineReason").isNull()).isTrue();
        assertThat(body.has("offlineAt")).isTrue();

        publishHeartbeat(deviceId, collectorId, false, null);
        Device degraded = awaitDevice(deviceId,
                d -> Boolean.TRUE.equals(d.getOnline())
                        && Boolean.FALSE.equals(d.getReachable())
                        && d.getLastCollectSuccessAt() == null,
                Duration.ofSeconds(3));
        assertThat(degraded).isNotNull();
        assertThat(degraded.getOnline()).isTrue();
        assertThat(degraded.getReachable()).isFalse();
        assertThat(degraded.getCollectorId()).isEqualTo(collectorId);

        Device timedOut = awaitDevice(deviceId,
                d -> Boolean.FALSE.equals(d.getOnline()) && "HEARTBEAT_TIMEOUT".equals(d.getOfflineReason()),
                Duration.ofSeconds(5));
        assertThat(timedOut).isNotNull();
        assertThat(timedOut.getOnline()).isFalse();
        assertThat(timedOut.getReachable()).isFalse();
        assertThat(timedOut.getOfflineAt()).isNotNull();
    }

    @Test
    void collectorStatusUsesTimestampOrderingAndOfflinesDevices() throws Exception {
        String collectorId = newCollectorId();
        String deviceA = createDevice(true);
        String deviceB = createDevice(true);
        long epoch = System.currentTimeMillis();

        publishHeartbeat(deviceA, collectorId, true, epoch);
        publishHeartbeat(deviceB, collectorId, true, epoch);
        awaitDevice(deviceA, d -> Boolean.TRUE.equals(d.getOnline()), Duration.ofSeconds(3));
        awaitDevice(deviceB, d -> Boolean.TRUE.equals(d.getOnline()), Duration.ofSeconds(3));

        publishCollectorStatus(collectorId, "OFFLINE", "LWT", epoch);
        Device aOffline = awaitDevice(deviceA,
                d -> Boolean.FALSE.equals(d.getOnline()) && "LWT".equals(d.getOfflineReason()),
                Duration.ofSeconds(3));
        Device bOffline = awaitDevice(deviceB,
                d -> Boolean.FALSE.equals(d.getOnline()) && "LWT".equals(d.getOfflineReason()),
                Duration.ofSeconds(3));
        assertThat(aOffline).isNotNull();
        assertThat(aOffline.getReachable()).isFalse();
        assertThat(aOffline.getOfflineAt()).isNotNull();
        assertThat(bOffline).isNotNull();
        assertThat(bOffline.getOfflineReason()).isEqualTo("LWT");

        CollectorStatus offlineRow = collectorStatusMapper.selectById(collectorId);
        assertThat(offlineRow).isNotNull();
        assertThat(offlineRow.getStatus()).isEqualTo("OFFLINE");
        assertThat(offlineRow.getReason()).isEqualTo("LWT");
        assertThat(offlineRow.getStatusTime()).isEqualTo(epoch);

        publishCollectorStatus(collectorId, "ONLINE", "CONNECTED", epoch - 1);
        String barrierCollectorId = newCollectorId();
        publishCollectorStatus(barrierCollectorId, "ONLINE", "CONNECTED", 1L);
        awaitCollectorStatus(barrierCollectorId, s -> "ONLINE".equals(s.getStatus()), Duration.ofSeconds(3));

        CollectorStatus stillOffline = collectorStatusMapper.selectById(collectorId);
        assertThat(stillOffline.getStatus()).isEqualTo("OFFLINE");
        assertThat(stillOffline.getReason()).isEqualTo("LWT");
        assertThat(stillOffline.getStatusTime()).isEqualTo(epoch);
        assertThat(loadDevice(deviceA).getOnline()).isFalse();
        assertThat(loadDevice(deviceB).getOnline()).isFalse();

        publishCollectorStatus(collectorId, "ONLINE", "CONNECTED", epoch);
        awaitCollectorStatus(collectorId,
                s -> "ONLINE".equals(s.getStatus()) && s.getStatusTime() == epoch,
                Duration.ofSeconds(3));
        assertThat(loadDevice(deviceA).getOnline()).isFalse();
        assertThat(loadDevice(deviceB).getOnline()).isFalse();

        publishHeartbeat(deviceA, collectorId, true, System.currentTimeMillis());
        Device recovered = awaitDevice(deviceA,
                d -> Boolean.TRUE.equals(d.getOnline()) && d.getOfflineReason() == null,
                Duration.ofSeconds(3));
        assertThat(recovered).isNotNull();

        publishHeartbeat(deviceA, collectorId, true, System.currentTimeMillis());
        publishHeartbeat(deviceB, collectorId, true, System.currentTimeMillis());
        long unknownReasonTs = epoch + 5;
        publishCollectorStatus(collectorId, "OFFLINE", "Mystery", unknownReasonTs);
        Device bUnknownReason = awaitDevice(deviceB,
                d -> Boolean.FALSE.equals(d.getOnline()) && "COLLECTOR_OFFLINE".equals(d.getOfflineReason()),
                Duration.ofSeconds(3));
        assertThat(bUnknownReason).isNotNull();
        assertThat(bUnknownReason.getReachable()).isFalse();
        CollectorStatus normalizedRow = awaitCollectorStatus(collectorId,
                s -> "OFFLINE".equals(s.getStatus()) && s.getStatusTime() == unknownReasonTs,
                Duration.ofSeconds(3));
        assertThat(normalizedRow.getReason()).isEqualTo("COLLECTOR_OFFLINE");
        Device aOfflinedToo = awaitDevice(deviceA,
                d -> Boolean.FALSE.equals(d.getOnline()) && "COLLECTOR_OFFLINE".equals(d.getOfflineReason()),
                Duration.ofSeconds(3));
        assertThat(aOfflinedToo).isNotNull();

        publishHeartbeat(deviceA, collectorId, true, System.currentTimeMillis());
        long shutdownTs = epoch + 10;
        publishCollectorStatus(collectorId, "OFFLINE", "SHUTDOWN", shutdownTs);
        Device aShutdown = awaitDevice(deviceA,
                d -> Boolean.FALSE.equals(d.getOnline()) && "SHUTDOWN".equals(d.getOfflineReason()),
                Duration.ofSeconds(3));
        assertThat(aShutdown).isNotNull();
        CollectorStatus shutdownRow = awaitCollectorStatus(collectorId,
                s -> "OFFLINE".equals(s.getStatus()) && s.getStatusTime() == shutdownTs,
                Duration.ofSeconds(3));
        assertThat(shutdownRow.getReason()).isEqualTo("SHUTDOWN");
    }

    @Test
    void disableReenableAndDeleteBoundaries() throws Exception {
        String collectorId = newCollectorId();
        String deviceId = createDevice(true);
        String barrierDevice = createDevice(true);

        publishHeartbeat(deviceId, collectorId, true, System.currentTimeMillis());
        Device online = awaitDevice(deviceId, d -> Boolean.TRUE.equals(d.getOnline()), Duration.ofSeconds(3));
        assertThat(online).isNotNull();
        LocalDateTime heartbeatAt = online.getLastHeartbeatAt();

        Device renamed = deviceManagementService.updateDevice(deviceId,
                new DeviceUpdateRequest("状态测试设备改名", "MODBUS_TCP", "127.0.0.1", 502, 1, true, null));
        assertThat(renamed.getOnline()).isTrue();
        assertThat(renamed.getReachable()).isTrue();
        assertThat(renamed.getLastHeartbeatAt()).isEqualTo(heartbeatAt);

        Device disabled = deviceManagementService.updateDevice(deviceId,
                new DeviceUpdateRequest("状态测试设备改名", "MODBUS_TCP", "127.0.0.1", 502, 1, false, null));
        assertThat(disabled.getOnline()).isFalse();
        assertThat(disabled.getReachable()).isFalse();
        assertThat(disabled.getOfflineReason()).isEqualTo("DISABLED");
        assertThat(disabled.getOfflineAt()).isNotNull();
        LocalDateTime disabledAt = disabled.getOfflineAt();

        publishHeartbeat(deviceId, collectorId, true, System.currentTimeMillis());
        publishHeartbeat(barrierDevice, collectorId, true, System.currentTimeMillis());
        awaitDevice(barrierDevice, d -> Boolean.TRUE.equals(d.getOnline()), Duration.ofSeconds(3));
        Device stillDisabled = loadDevice(deviceId);
        assertThat(stillDisabled.getOnline()).isFalse();
        assertThat(stillDisabled.getReachable()).isFalse();
        assertThat(stillDisabled.getOfflineReason()).isEqualTo("DISABLED");
        assertThat(stillDisabled.getOfflineAt()).isEqualTo(disabledAt);

        Device reenabled = deviceManagementService.updateDevice(deviceId,
                new DeviceUpdateRequest("状态测试设备改名", "MODBUS_TCP", "127.0.0.1", 502, 1, true, null));
        assertThat(reenabled.getEnabled()).isTrue();
        assertThat(reenabled.getOnline()).isFalse();
        assertThat(reenabled.getOfflineReason()).isEqualTo("DISABLED");
        assertThat(reenabled.getOfflineAt()).isEqualTo(disabledAt);

        LocalDateTime staleReceivedAt = disabledAt.minusSeconds(1);
        deviceStatusService.applyHeartbeats(List.of(
                new HeartbeatUpdate(deviceId, collectorId, true, null, staleReceivedAt)));
        Device afterStaleHeartbeat = loadDevice(deviceId);
        assertThat(afterStaleHeartbeat.getOnline()).isFalse();
        assertThat(afterStaleHeartbeat.getOfflineReason()).isEqualTo("DISABLED");
        assertThat(afterStaleHeartbeat.getOfflineAt()).isEqualTo(disabledAt);

        publishHeartbeat(deviceId, collectorId, true, System.currentTimeMillis());
        Device backOnline = awaitDevice(deviceId,
                d -> Boolean.TRUE.equals(d.getOnline()) && d.getOfflineReason() == null,
                Duration.ofSeconds(3));
        assertThat(backOnline).isNotNull();
        assertThat(backOnline.getReachable()).isTrue();

        LocalDateTime barrierHeartbeatAt = loadDevice(barrierDevice).getLastHeartbeatAt();
        deviceManagementService.deleteDevice(deviceId, true);
        publishHeartbeat(deviceId, collectorId, true, System.currentTimeMillis());
        publishHeartbeat(barrierDevice, collectorId, true, System.currentTimeMillis());
        Device barrierUpdated = awaitDevice(barrierDevice,
                d -> d.getLastHeartbeatAt() != null && d.getLastHeartbeatAt().isAfter(barrierHeartbeatAt),
                Duration.ofSeconds(3));
        assertThat(barrierUpdated).isNotNull();
        assertThat(loadDevice(deviceId)).isNull();

        String disabledDeviceId = "st-" + shortId();
        Device createdDisabled = deviceManagementService.createDevice(new DeviceCreateRequest(
                disabledDeviceId, "禁用创建设备", null, "127.0.0.1", null, null, false, null));
        createdDeviceIds.add(disabledDeviceId);
        assertThat(createdDisabled.getEnabled()).isFalse();
        assertThat(createdDisabled.getOnline()).isFalse();
        assertThat(createdDisabled.getReachable()).isFalse();
        assertThat(createdDisabled.getOfflineReason()).isEqualTo("DISABLED");
        assertThat(createdDisabled.getOfflineAt()).isNotNull();
    }

    private String createDevice(boolean enabled) {
        String deviceId = "st-" + shortId();
        deviceManagementService.createDevice(new DeviceCreateRequest(
                deviceId, "状态测试设备", null, "127.0.0.1", null, null, enabled, null));
        createdDeviceIds.add(deviceId);
        return deviceId;
    }

    private String newCollectorId() {
        String collectorId = "col-" + shortId();
        createdCollectorIds.add(collectorId);
        return collectorId;
    }

    private Device loadDevice(String deviceId) {
        return deviceMapper.selectOne(new LambdaQueryWrapper<Device>()
                .eq(Device::getDeviceId, deviceId));
    }

    private Device awaitDevice(String deviceId, Predicate<Device> condition, Duration timeout)
            throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        Device current = null;
        while (System.nanoTime() < deadline) {
            current = loadDevice(deviceId);
            if (current != null && condition.test(current)) {
                return current;
            }
            Thread.sleep(50L);
        }
        return current;
    }

    private CollectorStatus awaitCollectorStatus(String collectorId, Predicate<CollectorStatus> condition,
                                                 Duration timeout) throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        CollectorStatus current = null;
        while (System.nanoTime() < deadline) {
            current = collectorStatusMapper.selectById(collectorId);
            if (current != null && condition.test(current)) {
                return current;
            }
            Thread.sleep(50L);
        }
        return current;
    }

    private void publishHeartbeat(String deviceId, String collectorId, boolean reachable, Long lastSuccess)
            throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("deviceId", deviceId);
        payload.put("collectorId", collectorId);
        payload.put("timestamp", System.currentTimeMillis());
        payload.put("modbusReachable", reachable);
        payload.put("lastCollectSuccessAt", lastSuccess);
        publish("device/" + deviceId + "/heartbeat", payload);
    }

    private void publishCollectorStatus(String collectorId, String status, String reason, long timestamp)
            throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("collectorId", collectorId);
        payload.put("status", status);
        payload.put("reason", reason);
        payload.put("timestamp", timestamp);
        publish("collector/" + collectorId + "/status", payload);
    }

    private void publish(String topic, Object payload) throws Exception {
        if (publisher == null) {
            publisher = new MqttClient(
                    "tcp://" + EMQX.getHost() + ":" + EMQX.getMappedPort(1883),
                    "status-it-pub-" + shortId(),
                    new MemoryPersistence());
            MqttConnectOptions options = new MqttConnectOptions();
            options.setCleanSession(true);
            options.setAutomaticReconnect(false);
            publisher.connect(options);
        }
        byte[] bytes = objectMapper.writeValueAsBytes(payload);
        MqttMessage message = new MqttMessage(bytes);
        message.setQos(1);
        message.setRetained(false);
        publisher.publish(topic, message);
    }

    private long toEpochMillis(LocalDateTime value) {
        return value.atZone(ZONE).toInstant().toEpochMilli();
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode envelope = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        JsonNode response = envelope.path("code").asInt(-1) == 0 && envelope.has("data")
                ? envelope.get("data") : envelope;
        return response.get("token").asText();
    }

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
