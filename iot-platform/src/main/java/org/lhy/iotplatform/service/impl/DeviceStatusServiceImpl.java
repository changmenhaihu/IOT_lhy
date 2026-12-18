package org.lhy.iotplatform.service.impl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.DeviceStatusProperties;
import org.lhy.iotplatform.dto.status.CollectorStatusEvent;
import org.lhy.iotplatform.dto.status.HeartbeatUpdate;
import org.lhy.iotplatform.entity.CollectorStatus;
import org.lhy.iotplatform.mapper.CollectorStatusMapper;
import org.lhy.iotplatform.service.DeviceStatusService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.sql.Types;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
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
            """;

    private final JdbcTemplate jdbcTemplate;
    private final CollectorStatusMapper collectorStatusMapper;
    private final DeviceStatusProperties properties;

    @Override
    public void applyHeartbeats(List<HeartbeatUpdate> updates) {
        if (updates == null || updates.isEmpty()) {
            return;
        }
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

        int offlineCount = jdbcTemplate.update(COLLECTOR_OFFLINE_SQL,
                toTimestamp(event.receivedAt()),
                reason,
                event.collectorId(),
                toTimestamp(event.receivedAt()));
        log.info("采集器离线 collectorId={} reason={} offlineDevices={}",
                event.collectorId(), reason, offlineCount);
    }

    @Override
    public void markDisabled(String deviceId, LocalDateTime offlineAt) {
        LocalDateTime effectiveTime = offlineAt == null
                ? nowMillis() : offlineAt.truncatedTo(ChronoUnit.MILLIS);
        jdbcTemplate.update(DISABLED_SQL, toTimestamp(effectiveTime), deviceId);
    }

    @Override
    @Scheduled(fixedDelayString = "${iot.device-status.check-interval-ms:5000}")
    public int markHeartbeatTimeouts() {
        try {
            LocalDateTime now = nowMillis();
            long timeoutMs = Math.max(1, properties.getHeartbeatTimeoutMs());
            LocalDateTime threshold = now.minus(Duration.ofMillis(timeoutMs));
            int updated = jdbcTemplate.update(TIMEOUT_SQL,
                    toTimestamp(now), toTimestamp(threshold));
            if (updated > 0) {
                log.info("心跳超时离线 devices={} timeoutMs={}", updated, timeoutMs);
            }
            return updated;
        } catch (Exception e) {
            log.warn("心跳超时扫描失败: {}", e.toString());
            return 0;
        }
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
}
