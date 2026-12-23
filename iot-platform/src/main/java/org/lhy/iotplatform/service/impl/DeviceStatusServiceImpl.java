package org.lhy.iotplatform.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.DeviceStatusProperties;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.dto.status.CollectorStatusEvent;
import org.lhy.iotplatform.dto.status.HeartbeatUpdate;
import org.lhy.iotplatform.dto.dashboard.DeviceStatusPayload;
import org.lhy.iotplatform.entity.CollectorStatus;
import org.lhy.iotplatform.entity.DeviceStatusHistory;
import org.lhy.iotplatform.event.DeviceStatusChangedEvent;
import org.lhy.iotplatform.mapper.CollectorStatusMapper;
import org.lhy.iotplatform.mapper.DeviceStatusHistoryMapper;
import org.lhy.iotplatform.service.DeviceStatusService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionAspectSupport;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceStatusServiceImpl implements DeviceStatusService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String STATUS_ONLINE = "ONLINE";
    private static final String STATUS_OFFLINE = "OFFLINE";
    private static final String REASON_COLLECTOR_OFFLINE = "COLLECTOR_OFFLINE";
    private static final Set<String> OFFLINE_REASONS = Set.of("LWT", "SHUTDOWN");
    private static final int MAX_REASON_LENGTH = 32;

    private static final String HEARTBEAT_UPDATE_SQL = """
            UPDATE device
            SET online = 1,
                reachable = ?,
                last_collect_success_at = ?,
                last_heartbeat_at = ?,
                collector_id = ?,
                offline_reason = NULL
            WHERE device_id = ?
              AND enabled = 1
              AND (offline_at IS NULL OR offline_at <= ?)
              AND (last_heartbeat_at IS NULL OR last_heartbeat_at <= ?)
            """;
    private static final int[] HEARTBEAT_ARG_TYPES = {
            Types.TINYINT, Types.TIMESTAMP, Types.TIMESTAMP, Types.VARCHAR,
            Types.VARCHAR, Types.TIMESTAMP, Types.TIMESTAMP
    };

    private static final String COLLECTOR_OFFLINE_SQL = """
            UPDATE device
            SET online = 0,
                reachable = 0,
                offline_at = ?,
                offline_reason = ?
            WHERE collector_id = ?
              AND online = 1
              AND enabled = 1
              AND (last_heartbeat_at IS NULL OR last_heartbeat_at <= ?)
              AND device_id = ?
            """;

    private static final String DISABLED_SQL = """
            UPDATE device
            SET online = 0,
                reachable = 0,
                offline_at = ?,
                offline_reason = 'DISABLED'
            WHERE device_id = ?
              AND enabled = 0
            """;

    private static final String TIMEOUT_SQL = """
            UPDATE device
            SET online = 0,
                reachable = 0,
                offline_at = ?,
                offline_reason = 'HEARTBEAT_TIMEOUT'
            WHERE online = 1
              AND enabled = 1
              AND (last_heartbeat_at IS NULL OR last_heartbeat_at < ?)
              AND device_id = ?
            """;

    private static final String SELECT_COLLECTOR_OFFLINE_TARGETS_SQL = """
            SELECT device_id, collector_id FROM device
            WHERE collector_id = ?
              AND online = 1
              AND enabled = 1
              AND (last_heartbeat_at IS NULL OR last_heartbeat_at <= ?)
            ORDER BY device_id
            FOR UPDATE
            """;

    private static final String SELECT_TIMEOUT_TARGETS_SQL = """
            SELECT device_id, collector_id FROM device
            WHERE online = 1
              AND enabled = 1
              AND (last_heartbeat_at IS NULL OR last_heartbeat_at < ?)
            ORDER BY device_id
            FOR UPDATE
            """;

    private final JdbcTemplate jdbcTemplate;
    private final CollectorStatusMapper collectorStatusMapper;
    private final DeviceStatusHistoryMapper deviceStatusHistoryMapper;
    private final DeviceStatusProperties properties;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void applyHeartbeats(List<HeartbeatUpdate> updates) {
        if (updates == null || updates.isEmpty()) {
            return;
        }
        List<String> deviceIds = updates.stream().map(HeartbeatUpdate::deviceId).distinct().toList();
        Map<String, StatusSnapshot> before = snapshot(deviceIds);
        List<Object[]> batchArgs = updates.stream()
                .map(update -> new Object[]{
                        update.reachable() ? 1 : 0,
                        toTimestamp(update.lastCollectSuccessAt()),
                        toTimestamp(update.receivedAt()),
                        update.collectorId(),
                        update.deviceId(),
                        toTimestamp(update.receivedAt()),
                        toTimestamp(update.receivedAt())
                })
                .toList();
        int[] affected;
        try {
            affected = jdbcTemplate.batchUpdate(HEARTBEAT_UPDATE_SQL, batchArgs, HEARTBEAT_ARG_TYPES);
        } catch (Exception e) {
            log.warn("批量更新心跳状态失败 devices={}: {}", updates.size(), e.toString());
            return;
        }
        int updated = 0;
        for (int count : affected) {
            if (count > 0) {
                updated++;
            }
        }
        log.debug("心跳状态批量更新完成 total={} updated={}", updates.size(), updated);

        // 只在 online 真正翻转时记录历史；心跳只会把离线设备带上来
        Map<String, StatusSnapshot> after = snapshot(deviceIds);
        for (HeartbeatUpdate update : updates) {
            StatusSnapshot oldState = before.get(update.deviceId());
            StatusSnapshot newState = after.get(update.deviceId());
            if (oldState != null && newState != null && oldState.online() != newState.online()) {
                writeHistory(update.deviceId(), newState.online(), newState.reachable(),
                        null, newState.collectorId(), update.receivedAt());
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void handleCollectorStatus(CollectorStatusEvent event) {
        CollectorStatus existing = collectorStatusMapper.selectById(event.collectorId());
        if (existing != null && event.statusTimestamp() < existing.getStatusTime()) {
            log.debug("忽略迟到的采集器状态 collectorId={} status={} timestamp={} storedTimestamp={}",
                    event.collectorId(), event.status(), event.statusTimestamp(), existing.getStatusTime());
            return;
        }

        String status = event.status().toUpperCase(Locale.ROOT);
        String reason = normalizeReason(status, event.reason());
        if (existing == null) {
            CollectorStatus created = new CollectorStatus();
            created.setCollectorId(event.collectorId());
            created.setStatus(status);
            created.setReason(reason);
            created.setStatusTime(event.statusTimestamp());
            collectorStatusMapper.insert(created);
        } else {
            existing.setStatus(status);
            existing.setReason(reason);
            existing.setStatusTime(event.statusTimestamp());
            existing.setUpdatedAt(null);
            collectorStatusMapper.updateById(existing);
        }

        if (!STATUS_OFFLINE.equals(status)) {
            log.info("采集器上线 collectorId={} reason={}", event.collectorId(), reason);
            return;
        }

        List<Map<String, Object>> targets = jdbcTemplate.queryForList(
                SELECT_COLLECTOR_OFFLINE_TARGETS_SQL,
                event.collectorId(), toTimestamp(event.receivedAt()));
        int offlineCount = 0;
        for (Map<String, Object> row : targets) {
            String deviceId = stringOf(row.get("device_id"));
            int updated = jdbcTemplate.update(COLLECTOR_OFFLINE_SQL,
                    toTimestamp(event.receivedAt()),
                    reason,
                    event.collectorId(),
                    toTimestamp(event.receivedAt()),
                    deviceId);
            if (updated > 0) {
                offlineCount += updated;
                writeHistory(deviceId, false, false, reason,
                        stringOf(row.get("collector_id")), event.receivedAt());
            }
        }
        log.info("采集器离线 collectorId={} reason={} offlineDevices={}",
                event.collectorId(), reason, offlineCount);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markDisabled(String deviceId, LocalDateTime offlineAt) {
        LocalDateTime effectiveTime = offlineAt == null
                ? nowMillis() : offlineAt.truncatedTo(ChronoUnit.MILLIS);
        StatusSnapshot before = snapshot(List.of(deviceId)).get(deviceId);
        jdbcTemplate.update(DISABLED_SQL, toTimestamp(effectiveTime), deviceId);
        StatusSnapshot after = snapshot(List.of(deviceId)).get(deviceId);
        if (before != null && after != null && before.online() && !after.online()) {
            writeHistory(deviceId, false, false, "DISABLED", after.collectorId(), effectiveTime);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @Scheduled(fixedDelayString = "${iot.device-status.check-interval-ms:5000}")
    public int markHeartbeatTimeouts() {
        try {
            LocalDateTime now = nowMillis();
            long timeoutMs = Math.max(1, properties.getHeartbeatTimeoutMs());
            LocalDateTime threshold = now.minus(Duration.ofMillis(timeoutMs));
            List<Map<String, Object>> targets = jdbcTemplate.queryForList(
                    SELECT_TIMEOUT_TARGETS_SQL, toTimestamp(threshold));
            int updated = 0;
            for (Map<String, Object> row : targets) {
                String deviceId = stringOf(row.get("device_id"));
                int count = jdbcTemplate.update(TIMEOUT_SQL,
                        toTimestamp(now), toTimestamp(threshold), deviceId);
                if (count > 0) {
                    updated += count;
                    writeHistory(deviceId, false, false, "HEARTBEAT_TIMEOUT",
                            stringOf(row.get("collector_id")), now);
                }
            }
            if (updated > 0) {
                log.info("心跳超时离线 devices={} timeoutMs={}", updated, timeoutMs);
            }
            return updated;
        } catch (Exception e) {
            TransactionAspectSupport.currentTransactionStatus().setRollbackOnly();
            log.warn("心跳超时扫描失败: {}", e.toString());
            return 0;
        }
    }

    private Map<String, StatusSnapshot> snapshot(List<String> deviceIds) {
        if (deviceIds.isEmpty()) {
            return Map.of();
        }
        // 必须走 jdbcTemplate：调用方（如 updateDevice 禁用设备）可能处于 Spring 事务中，
        // 同事务的 MyBatis 一级缓存会复用 SqlSession，而状态更新由 jdbcTemplate 直接执行，
        // 缓存看不到变更，会导致 before/after 快照相同、误判 online 未翻转。
        String placeholders = String.join(",", Collections.nCopies(deviceIds.size(), "?"));
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT device_id, online, reachable, collector_id FROM device "
                        + "WHERE device_id IN (" + placeholders + ") ORDER BY device_id FOR UPDATE",
                deviceIds.toArray());
        Map<String, StatusSnapshot> result = new HashMap<>();
        for (Map<String, Object> row : rows) {
            Object reachable = row.get("reachable");
            result.put(stringOf(row.get("device_id")), new StatusSnapshot(
                    booleanOf(row.get("online")),
                    reachable == null ? null : booleanOf(reachable),
                    stringOf(row.get("collector_id"))));
        }
        return result;
    }

    private boolean booleanOf(Object value) {
        if (value instanceof Boolean bool) {
            return bool;
        }
        if (value instanceof Number number) {
            return number.intValue() != 0;
        }
        return value != null && Boolean.parseBoolean(value.toString());
    }

    private void writeHistory(String deviceId, boolean online, Boolean reachable,
                              String reason, String collectorId, LocalDateTime changedAt) {
        if (deviceId == null) {
            return;
        }
        try {
            DeviceStatusHistory history = new DeviceStatusHistory();
            history.setDeviceId(deviceId);
            history.setOnline(online);
            history.setReachable(reachable);
            history.setOfflineReason(reason);
            history.setCollectorId(collectorId);
            history.setChangedAt(changedAt);
            deviceStatusHistoryMapper.insert(history);
        } catch (Exception e) {
            log.warn("记录设备状态变更历史失败 deviceId={} online={}: {}", deviceId, online, e.toString());
        }
        // 状态翻转已发生，历史写入失败也不影响看板推送；监听器 AFTER_COMMIT 保证提交后才下发
        eventPublisher.publishEvent(new DeviceStatusChangedEvent(new DeviceStatusPayload(
                deviceId, online, reachable, reason, collectorId, changedAt)));
    }

    @Override
    public PageResult<DeviceStatusHistory> listStatusHistory(String deviceId, PageRequest pageRequest) {
        PageRequest page = pageRequest == null ? PageRequest.of(PageRequest.DEFAULT_PAGE, PageRequest.DEFAULT_SIZE) : pageRequest;
        LambdaQueryWrapper<DeviceStatusHistory> query = new LambdaQueryWrapper<DeviceStatusHistory>()
                .eq(deviceId != null && !deviceId.isBlank(), DeviceStatusHistory::getDeviceId, deviceId)
                .orderByDesc(DeviceStatusHistory::getChangedAt)
                .orderByDesc(DeviceStatusHistory::getId);
        Page<DeviceStatusHistory> result = deviceStatusHistoryMapper.selectPage(
                new Page<>(page.page(), page.size()), query);
        return new PageResult<>(result.getRecords(), result.getTotal(), result.getCurrent(), result.getSize());
    }

    private String stringOf(Object value) {
        return value == null ? null : value.toString();
    }

    private String normalizeReason(String status, String rawReason) {
        String reason = rawReason == null ? "" : rawReason.trim().toUpperCase(Locale.ROOT);
        if (STATUS_OFFLINE.equals(status)) {
            if (!OFFLINE_REASONS.contains(reason)) {
                reason = REASON_COLLECTOR_OFFLINE;
            }
        } else if (reason.isEmpty()) {
            reason = "CONNECTED";
        }
        if (reason.length() > MAX_REASON_LENGTH) {
            reason = reason.substring(0, MAX_REASON_LENGTH);
        }
        return reason;
    }

    private LocalDateTime nowMillis() {
        return LocalDateTime.now(ZONE).truncatedTo(ChronoUnit.MILLIS);
    }

    private Timestamp toTimestamp(LocalDateTime value) {
        return value == null ? null : Timestamp.from(value.atZone(ZONE).toInstant());
    }

    public static long currentEpochMillis() {
        return Instant.now().toEpochMilli();
    }

    private record StatusSnapshot(boolean online, Boolean reachable, String collectorId) {
    }
}
