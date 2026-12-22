package org.lhy.iotplatform;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.dto.management.DeviceCreateRequest;
import org.lhy.iotplatform.dto.management.DeviceUpdateRequest;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.dto.status.HeartbeatUpdate;
import org.lhy.iotplatform.entity.DeviceStatusHistory;
import org.lhy.iotplatform.service.DeviceManagementService;
import org.lhy.iotplatform.service.DeviceStatusService;
import org.lhy.iotplatform.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class DeviceStatusHistoryIntegrationTest extends AbstractIntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    @Autowired
    private DeviceManagementService deviceManagementService;

    @Autowired
    private DeviceStatusService deviceStatusService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final List<String> createdDeviceIds = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (String deviceId : createdDeviceIds) {
            jdbcTemplate.update("DELETE FROM device_status_history WHERE device_id = ?", deviceId);
            try {
                deviceManagementService.deleteDevice(deviceId, true);
            } catch (Exception ignored) {
                // 已清理
            }
        }
        createdDeviceIds.clear();
    }

    @Test
    void recordsHistoryOnlyWhenOnlineStateFlips() {
        String deviceId = createDevice();
        String collectorId = "hist-col-" + UUID.randomUUID().toString().substring(0, 8);

        // 首次上线：0 -> 1，应记录一条上线历史
        applyHeartbeat(deviceId, collectorId, true, LocalDateTime.now(ZONE).plusSeconds(10));
        List<DeviceStatusHistory> afterOnline = history(deviceId);
        assertThat(afterOnline).hasSize(1);
        assertThat(afterOnline.get(0).getOnline()).isTrue();
        assertThat(afterOnline.get(0).getOfflineReason()).isNull();
        assertThat(afterOnline.get(0).getCollectorId()).isEqualTo(collectorId);

        // 重复心跳但 online 未变：不应新增历史
        applyHeartbeat(deviceId, collectorId, false, LocalDateTime.now(ZONE).plusSeconds(11));
        assertThat(history(deviceId)).hasSize(1);

        // 禁用导致 1 -> 0：应记录一条离线历史，原因为 DISABLED
        disableDevice(deviceId);
        List<DeviceStatusHistory> afterDisabled = history(deviceId);
        assertThat(afterDisabled).hasSize(2);
        assertThat(afterDisabled).filteredOn(h -> !h.getOnline())
                .singleElement()
                .satisfies(h -> {
                    assertThat(h.getOfflineReason()).isEqualTo("DISABLED");
                    assertThat(h.getReachable()).isFalse();
                });

        // 重复禁用：online 已是 0，不应新增历史
        disableDevice(deviceId);
        assertThat(history(deviceId)).hasSize(2);
    }

    @Test
    void historyPaginationFiltersByDevice() {
        String deviceA = createDevice();
        String deviceB = createDevice();
        String collectorId = "hist-col-" + UUID.randomUUID().toString().substring(0, 8);
        LocalDateTime future = LocalDateTime.now(ZONE).plusSeconds(10);
        applyHeartbeat(deviceA, collectorId, true, future.minusSeconds(3));
        disableDevice(deviceA);
        // 重新启用后再上线，产生第三条翻转历史
        enableDevice(deviceA);
        applyHeartbeat(deviceA, collectorId, true, future);
        applyHeartbeat(deviceB, collectorId, true, future.plusSeconds(1));

        PageResult<DeviceStatusHistory> pageA = deviceStatusService.listStatusHistory(deviceA, PageRequest.of(1, 2));
        assertThat(pageA.total()).isEqualTo(3);
        assertThat(pageA.records()).hasSize(2);
        assertThat(pageA.records()).allMatch(h -> deviceA.equals(h.getDeviceId()));
        assertThat(pageA.records().get(0).getChangedAt()).isAfterOrEqualTo(pageA.records().get(1).getChangedAt());

        PageResult<DeviceStatusHistory> pageB = deviceStatusService.listStatusHistory(deviceB, PageRequest.of(1, 10));
        assertThat(pageB.total()).isEqualTo(1);
        assertThat(pageB.records().get(0).getDeviceId()).isEqualTo(deviceB);
    }

    private void applyHeartbeat(String deviceId, String collectorId, boolean reachable, LocalDateTime receivedAt) {
        deviceStatusService.applyHeartbeats(List.of(
                new HeartbeatUpdate(deviceId, collectorId, reachable, null, receivedAt)));
    }

    private void disableDevice(String deviceId) {
        deviceManagementService.updateDevice(deviceId, new DeviceUpdateRequest(
                "状态历史测试设备", "MODBUS_TCP", "127.0.0.1", 502, 1, false, "测试"));
    }

    private void enableDevice(String deviceId) {
        deviceManagementService.updateDevice(deviceId, new DeviceUpdateRequest(
                "状态历史测试设备", "MODBUS_TCP", "127.0.0.1", 502, 1, true, "测试"));
    }

    private List<DeviceStatusHistory> history(String deviceId) {
        return jdbcTemplate.query(
                "SELECT device_id, online, reachable, offline_reason, collector_id, changed_at "
                        + "FROM device_status_history WHERE device_id = ? ORDER BY changed_at ASC, id ASC",
                (rs, rowNum) -> {
                    DeviceStatusHistory h = new DeviceStatusHistory();
                    h.setDeviceId(rs.getString("device_id"));
                    h.setOnline(rs.getBoolean("online"));
                    h.setReachable(rs.getObject("reachable") == null ? null : rs.getBoolean("reachable"));
                    h.setOfflineReason(rs.getString("offline_reason"));
                    h.setCollectorId(rs.getString("collector_id"));
                    h.setChangedAt(rs.getTimestamp("changed_at").toLocalDateTime());
                    return h;
                }, deviceId);
    }

    private String createDevice() {
        String deviceId = "hist-dev-" + UUID.randomUUID().toString().substring(0, 8);
        deviceManagementService.createDevice(new DeviceCreateRequest(
                deviceId, "状态历史测试设备", "MODBUS_TCP", "127.0.0.1", 502, 1, true, "测试"));
        createdDeviceIds.add(deviceId);
        return deviceId;
    }
}
