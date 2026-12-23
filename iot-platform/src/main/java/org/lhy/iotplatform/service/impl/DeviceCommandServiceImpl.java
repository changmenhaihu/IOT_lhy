package org.lhy.iotplatform.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.command.CommandPublisher;
import org.lhy.iotplatform.config.CommandProperties;
import org.lhy.iotplatform.config.OfflinePolicy;
import org.lhy.iotplatform.dto.command.CommandAckEvent;
import org.lhy.iotplatform.dto.command.CommandMessage;
import org.lhy.iotplatform.dto.command.CommandStatusResponse;
import org.lhy.iotplatform.dto.control.PointControlResponse;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.entity.Device;
import org.lhy.iotplatform.entity.DeviceCommand;
import org.lhy.iotplatform.entity.DevicePoint;
import org.lhy.iotplatform.event.CommandStatusChangedEvent;
import org.lhy.iotplatform.exception.ApiException;
import org.lhy.iotplatform.mapper.DeviceCommandMapper;
import org.lhy.iotplatform.service.DeviceCommandService;
import org.lhy.iotplatform.service.DeviceManagementService;
import org.lhy.iotplatform.validation.PointValueValidator;
import org.lhy.iotplatform.validation.TaskCoverageValidator;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceCommandServiceImpl implements DeviceCommandService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String STATUS_SENT = "SENT";
    private static final String STATUS_SUCCESS = "SUCCESS";
    private static final String STATUS_FAILED = "FAILED";
    private static final String STATUS_TIMEOUT = "TIMEOUT";
    private static final String STATUS_CANCELLED = "CANCELLED";
    private static final String ERROR_ACK_TIMEOUT = "ACK_TIMEOUT";
    private static final String ERROR_CANCELLED = "CANCELLED";
    private static final String ERROR_MESSAGE_ACK_TIMEOUT = "在最大尝试次数内未收到设备执行回执";
    private static final long EXPIRES_GRACE_MS = 5000L;
    private static final int SCAN_BATCH_SIZE = 100;
    private static final int MAX_ACK_UPDATE_RETRIES = 3;
    private static final int MAX_ERROR_CODE_LENGTH = 64;
    private static final int MAX_ERROR_MESSAGE_LENGTH = 255;

    private static final String INSERT_SQL = """
            INSERT INTO device_command
                (command_id, device_id, point_key, command_value, status, attempt, max_attempts,
                 next_retry_at, expires_at, last_sent_at, late_ack, created_at, updated_at)
            VALUES (?, ?, ?, ?, 'SENT', 1, ?, ?, ?, ?, 0, ?, ?)
            """;

    private static final String MARK_INITIAL_PUBLISH_FAILED_SQL = """
            UPDATE device_command
            SET next_retry_at = ?, updated_at = ?
            WHERE command_id = ?
              AND status = 'SENT'
              AND attempt = 1
            """;

    private static final String SELECT_DUE_COMMANDS_SQL = """
            SELECT command_id FROM device_command
            WHERE status = 'SENT'
              AND next_retry_at IS NOT NULL
              AND next_retry_at <= ?
            ORDER BY next_retry_at ASC
            LIMIT ?
            """;

    private static final String RETRY_CLAIM_SQL = """
            UPDATE device_command
            SET attempt = attempt + 1,
                last_sent_at = ?,
                next_retry_at = ?,
                updated_at = ?
            WHERE command_id = ?
              AND status = 'SENT'
              AND attempt = ?
              AND next_retry_at <= ?
              AND attempt < max_attempts
            """;

    private static final String TIMEOUT_MARK_SQL = """
            UPDATE device_command
            SET status = 'TIMEOUT',
                error_code = ?,
                error_message = ?,
                timeout_at = ?,
                next_retry_at = NULL,
                updated_at = ?
            WHERE command_id = ?
              AND status = 'SENT'
              AND attempt = ?
              AND next_retry_at <= ?
            """;

    private static final String SENT_SUCCESS_SQL = """
            UPDATE device_command
            SET status = 'SUCCESS',
                acked_at = ?,
                next_retry_at = NULL,
                error_code = NULL,
                error_message = NULL,
                updated_at = ?
            WHERE command_id = ?
              AND status = 'SENT'
            """;

    private static final String SENT_FAILED_SQL = """
            UPDATE device_command
            SET status = 'FAILED',
                acked_at = ?,
                next_retry_at = NULL,
                error_code = ?,
                error_message = ?,
                updated_at = ?
            WHERE command_id = ?
              AND status = 'SENT'
              AND attempt = ?
            """;

    private static final String SENT_RETRYABLE_FAILURE_SQL = """
            UPDATE device_command
            SET error_code = ?,
                error_message = ?,
                updated_at = ?
            WHERE command_id = ?
              AND status = 'SENT'
              AND attempt = ?
            """;

    private static final String TIMEOUT_SUCCESS_SQL = """
            UPDATE device_command
            SET status = 'SUCCESS',
                late_ack = 1,
                acked_at = ?,
                next_retry_at = NULL,
                error_code = NULL,
                error_message = NULL,
                updated_at = ?
            WHERE command_id = ?
              AND status = 'TIMEOUT'
            """;

    private static final String TIMEOUT_FAILED_SQL = """
            UPDATE device_command
            SET status = 'FAILED',
                late_ack = 1,
                acked_at = ?,
                error_code = ?,
                error_message = ?,
                updated_at = ?
            WHERE command_id = ?
              AND status = 'TIMEOUT'
              AND attempt = ?
            """;

    private static final String CANCEL_SQL = """
            UPDATE device_command
            SET status = 'CANCELLED',
                error_code = ?,
                error_message = ?,
                next_retry_at = NULL,
                updated_at = ?
            WHERE command_id = ?
              AND status = 'SENT'
            """;

    private final JdbcTemplate jdbcTemplate;
    private final DeviceCommandMapper deviceCommandMapper;
    private final DeviceManagementService deviceManagementService;
    private final CommandPublisher commandPublisher;
    private final CommandProperties properties;
    private final ApplicationEventPublisher eventPublisher;

    @Override
    public PointControlResponse sendCommand(String deviceId, String pointKey, BigDecimal value) {
        Device device = deviceManagementService.getDevice(deviceId);
        if (!Boolean.TRUE.equals(device.getEnabled())) {
            throw ApiException.conflict("设备已禁用: " + deviceId);
        }
        if (properties.getOfflinePolicy() == OfflinePolicy.STRICT
                && !Boolean.TRUE.equals(device.getOnline())) {
            throw ApiException.conflict("设备离线，快速拒绝下发: " + deviceId);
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
        PointValueValidator.validate(point, value);
        if (!commandPublisher.isConnected()) {
            throw ApiException.serviceUnavailable("MQTT 控制发布端未连接");
        }

        int maxAttempts = Math.max(1, properties.getMaxAttempts());
        long ackTimeoutMs = Math.max(1L, properties.getAckTimeoutMs());
        LocalDateTime now = nowMillis();
        String commandId = UUID.randomUUID().toString();
        LocalDateTime nextRetryAt = now.plus(Duration.ofMillis(ackTimeoutMs));
        long expiresAtMs = toEpochMillis(now) + ackTimeoutMs * maxAttempts + EXPIRES_GRACE_MS;
        LocalDateTime expiresAt = LocalDateTime.ofInstant(Instant.ofEpochMilli(expiresAtMs), ZONE);

        jdbcTemplate.update(INSERT_SQL,
                commandId, deviceId, pointKey, value, maxAttempts,
                toTimestamp(nextRetryAt), toTimestamp(expiresAt), toTimestamp(now),
                toTimestamp(now), toTimestamp(now));

        CommandMessage message = new CommandMessage(commandId, pointKey, value, 1, toEpochMillis(now), expiresAtMs);
        try {
            commandPublisher.publish(deviceId, message);
        } catch (Exception e) {
            log.warn("控制指令首次发布失败，等待扫描重试 commandId={} device={} point={}: {}",
                    commandId, deviceId, pointKey, e.toString());
            markInitialPublishFailed(commandId);
        }
        log.info("控制指令已受理 commandId={} device={} point={} value={}", commandId, deviceId, pointKey, value);
        publishCommandStatus(commandId, now);
        return new PointControlResponse(commandId, deviceId, pointKey, value, STATUS_SENT, 1,
                "device/" + deviceId + "/cmd");
    }

    @Override
    public CommandStatusResponse getCommand(String commandId) {
        if (commandId == null || commandId.isBlank()) {
            throw ApiException.notFound("控制指令不存在: " + commandId);
        }
        DeviceCommand command = findCommand(commandId.trim());
        if (command == null) {
            throw ApiException.notFound("控制指令不存在: " + commandId);
        }
        return toStatusResponse(command);
    }

    @Override
    public PageResult<CommandStatusResponse> listCommands(PageRequest pageRequest, String deviceId, String status) {
        PageRequest page = pageRequest == null
                ? PageRequest.of(PageRequest.DEFAULT_PAGE, PageRequest.DEFAULT_SIZE) : pageRequest;
        String normalizedStatus = status == null || status.isBlank()
                ? null : status.trim().toUpperCase(Locale.ROOT);
        LambdaQueryWrapper<DeviceCommand> query = new LambdaQueryWrapper<DeviceCommand>()
                .eq(deviceId != null && !deviceId.isBlank(), DeviceCommand::getDeviceId, deviceId)
                .eq(normalizedStatus != null, DeviceCommand::getStatus, normalizedStatus)
                .orderByDesc(DeviceCommand::getCreatedAt)
                .orderByDesc(DeviceCommand::getId);
        Page<DeviceCommand> result = deviceCommandMapper.selectPage(
                new Page<>(page.page(), page.size()), query);
        List<CommandStatusResponse> records = result.getRecords().stream()
                .map(this::toStatusResponse)
                .toList();
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    @Override
    public void cancelCommand(String commandId) {
        DeviceCommand command = requireCommand(commandId);
        if (!STATUS_SENT.equals(command.getStatus())) {
            throw ApiException.conflict("仅 SENT 状态的指令可取消，当前状态: " + command.getStatus());
        }
        LocalDateTime now = nowMillis();
        int updated = jdbcTemplate.update(CANCEL_SQL,
                ERROR_CANCELLED, "人工取消指令", toTimestamp(now), command.getCommandId());
        if (updated == 0) {
            throw ApiException.conflict("指令状态已变化，取消失败: " + command.getCommandId());
        }
        log.info("控制指令已取消 commandId={} device={}", command.getCommandId(), command.getDeviceId());
        publishCommandStatus(command.getCommandId(), now);
    }

    @Override
    public PointControlResponse retryCommand(String commandId) {
        DeviceCommand original = requireCommand(commandId);
        String status = original.getStatus();
        if (!STATUS_FAILED.equals(status) && !STATUS_TIMEOUT.equals(status) && !STATUS_CANCELLED.equals(status)) {
            throw ApiException.conflict("仅 FAILED/TIMEOUT/CANCELLED 状态的指令可人工重试，当前状态: " + status);
        }
        log.info("人工重试控制指令，新建指令 commandId={} -> device={} point={}",
                original.getCommandId(), original.getDeviceId(), original.getPointKey());
        return sendCommand(original.getDeviceId(), original.getPointKey(), original.getCommandValue());
    }

    private DeviceCommand requireCommand(String commandId) {
        DeviceCommand command = commandId == null || commandId.isBlank()
                ? null : findCommand(commandId.trim());
        if (command == null) {
            throw ApiException.notFound("控制指令不存在: " + commandId);
        }
        return command;
    }

    private CommandStatusResponse toStatusResponse(DeviceCommand command) {
        return new CommandStatusResponse(
                command.getCommandId(),
                command.getDeviceId(),
                command.getPointKey(),
                normalizeValue(command.getCommandValue()),
                command.getStatus(),
                command.getAttempt() == null ? 0 : command.getAttempt(),
                command.getMaxAttempts() == null ? 0 : command.getMaxAttempts(),
                command.getErrorCode(),
                command.getErrorMessage(),
                Boolean.TRUE.equals(command.getLateAck()),
                command.getCreatedAt(),
                command.getLastSentAt(),
                command.getAckedAt(),
                command.getTimeoutAt()
        );
    }

    @Override
    public void applyAck(CommandAckEvent event) {
        if (event == null || event.commandId() == null || event.commandId().isBlank()) {
            return;
        }
        String ackStatus = event.status() == null ? "" : event.status().trim().toUpperCase(Locale.ROOT);
        if (!STATUS_SUCCESS.equals(ackStatus) && !STATUS_FAILED.equals(ackStatus)) {
            log.warn("忽略非法控制指令 ACK 状态 commandId={} status={}", event.commandId(), event.status());
            return;
        }
        String commandId = event.commandId().trim();
        LocalDateTime receivedAt = event.receivedAt() == null ? nowMillis() : event.receivedAt();

        for (int i = 0; i < MAX_ACK_UPDATE_RETRIES; i++) {
            DeviceCommand command = findCommand(commandId);
            if (command == null) {
                log.warn("忽略未知控制指令的 ACK commandId={} deviceId={}", commandId, event.deviceId());
                return;
            }
            if (!command.getDeviceId().equals(event.deviceId())) {
                log.warn("忽略设备不匹配的控制指令 ACK commandId={} ackDevice={} commandDevice={}",
                        commandId, event.deviceId(), command.getDeviceId());
                return;
            }
            String currentStatus = command.getStatus();
            int currentAttempt = command.getAttempt() == null ? 0 : command.getAttempt();
            int maxAttempts = command.getMaxAttempts() == null ? 1 : command.getMaxAttempts();
            int updated;
            if (STATUS_SENT.equals(currentStatus)) {
                if (STATUS_SUCCESS.equals(ackStatus)) {
                    updated = markSentSuccess(commandId, receivedAt);
                } else {
                    if (event.attempt() != currentAttempt) {
                        log.debug("忽略过期尝试的控制指令失败 ACK commandId={} ackAttempt={} currentAttempt={}",
                                commandId, event.attempt(), currentAttempt);
                        return;
                    }
                    if (!event.retryable() || event.attempt() >= maxAttempts) {
                        updated = markSentFailed(commandId, currentAttempt, event, receivedAt);
                    } else {
                        updated = recordRetryableFailure(commandId, currentAttempt, event, receivedAt);
                    }
                }
            } else if (STATUS_TIMEOUT.equals(currentStatus)) {
                if (STATUS_SUCCESS.equals(ackStatus)) {
                    updated = markLateSuccess(commandId, receivedAt);
                } else {
                    if (event.attempt() != currentAttempt) {
                        log.debug("忽略过期尝试的迟到失败 ACK commandId={} ackAttempt={} currentAttempt={}",
                                commandId, event.attempt(), currentAttempt);
                        return;
                    }
                    updated = markLateFailed(commandId, currentAttempt, event, receivedAt);
                }
            } else {
                log.debug("忽略终态控制指令的重复 ACK commandId={} status={} ackStatus={}",
                        commandId, currentStatus, ackStatus);
                return;
            }
            if (updated > 0) {
                log.info("处理控制指令 ACK commandId={} device={} collectorId={} ackStatus={} ackAttempt={} "
                                + "previousStatus={} retryable={}",
                        commandId, event.deviceId(), event.collectorId(), ackStatus, event.attempt(),
                        currentStatus, event.retryable());
                publishCommandStatus(commandId, receivedAt);
                return;
            }
        }
        log.warn("应用控制指令 ACK 失败（并发状态已变化） commandId={} ackStatus={} ackAttempt={}",
                commandId, ackStatus, event.attempt());
    }

    @Override
    @Scheduled(fixedDelayString = "${iot.command.scan-interval-ms:1000}")
    public int scanAndProcess() {
        try {
            LocalDateTime scanNow = nowMillis();
            List<String> commandIds = jdbcTemplate.queryForList(
                    SELECT_DUE_COMMANDS_SQL, String.class, toTimestamp(scanNow), SCAN_BATCH_SIZE);
            int processed = 0;
            for (String commandId : commandIds) {
                DeviceCommand command = findCommand(commandId);
                if (command == null) {
                    continue;
                }
                int currentAttempt = command.getAttempt() == null ? 0 : command.getAttempt();
                int maxAttempts = command.getMaxAttempts() == null ? 1 : command.getMaxAttempts();
                if (currentAttempt < maxAttempts) {
                    if (retryCommand(command, scanNow)) {
                        processed++;
                    }
                } else if (markTimeout(command, scanNow)) {
                    processed++;
                }
            }
            return processed;
        } catch (Exception e) {
            log.warn("控制指令重试/超时扫描失败: {}", e.toString());
            return 0;
        }
    }

    private void markInitialPublishFailed(String commandId) {
        LocalDateTime now = nowMillis();
        try {
            jdbcTemplate.update(MARK_INITIAL_PUBLISH_FAILED_SQL, toTimestamp(now), toTimestamp(now), commandId);
        } catch (Exception e) {
            log.warn("更新控制指令首发布失败时间失败 commandId={}: {}", commandId, e.toString());
        }
    }

    private boolean retryCommand(DeviceCommand command, LocalDateTime scanNow) {
        int currentAttempt = command.getAttempt();
        long ackTimeoutMs = Math.max(1L, properties.getAckTimeoutMs());
        LocalDateTime sendNow = nowMillis();
        LocalDateTime nextRetryAt = sendNow.plus(Duration.ofMillis(ackTimeoutMs));
        int updated = jdbcTemplate.update(RETRY_CLAIM_SQL,
                toTimestamp(sendNow), toTimestamp(nextRetryAt), toTimestamp(sendNow),
                command.getCommandId(), currentAttempt, toTimestamp(scanNow));
        if (updated == 0) {
            return false;
        }
        int newAttempt = currentAttempt + 1;
        CommandMessage message = new CommandMessage(
                command.getCommandId(),
                command.getPointKey(),
                command.getCommandValue(),
                newAttempt,
                toEpochMillis(command.getCreatedAt()),
                toEpochMillis(command.getExpiresAt()));
        try {
            commandPublisher.publish(command.getDeviceId(), message);
        } catch (Exception e) {
            log.warn("控制指令重试发布失败 commandId={} device={} attempt={}: {}",
                    command.getCommandId(), command.getDeviceId(), newAttempt, e.toString());
        }
        publishCommandStatus(command.getCommandId(), sendNow);
        return true;
    }

    private boolean markTimeout(DeviceCommand command, LocalDateTime scanNow) {
        LocalDateTime now = nowMillis();
        int updated = jdbcTemplate.update(TIMEOUT_MARK_SQL,
                ERROR_ACK_TIMEOUT, ERROR_MESSAGE_ACK_TIMEOUT, toTimestamp(now), toTimestamp(now),
                command.getCommandId(), command.getAttempt(), toTimestamp(scanNow));
        if (updated > 0) {
            log.info("控制指令超时 commandId={} device={} attempts={}",
                    command.getCommandId(), command.getDeviceId(), command.getAttempt());
            publishCommandStatus(command.getCommandId(), now);
            return true;
        }
        return false;
    }

    private int markSentSuccess(String commandId, LocalDateTime receivedAt) {
        return jdbcTemplate.update(SENT_SUCCESS_SQL,
                toTimestamp(receivedAt), toTimestamp(receivedAt), commandId);
    }

    private int markSentFailed(String commandId, int currentAttempt, CommandAckEvent event,
                               LocalDateTime receivedAt) {
        return jdbcTemplate.update(SENT_FAILED_SQL,
                toTimestamp(receivedAt), errorCode(event), errorMessage(event), toTimestamp(receivedAt),
                commandId, currentAttempt);
    }

    private int recordRetryableFailure(String commandId, int currentAttempt, CommandAckEvent event,
                                       LocalDateTime receivedAt) {
        return jdbcTemplate.update(SENT_RETRYABLE_FAILURE_SQL,
                errorCode(event), errorMessage(event), toTimestamp(receivedAt), commandId, currentAttempt);
    }

    private int markLateSuccess(String commandId, LocalDateTime receivedAt) {
        return jdbcTemplate.update(TIMEOUT_SUCCESS_SQL,
                toTimestamp(receivedAt), toTimestamp(receivedAt), commandId);
    }

    private int markLateFailed(String commandId, int currentAttempt, CommandAckEvent event,
                               LocalDateTime receivedAt) {
        return jdbcTemplate.update(TIMEOUT_FAILED_SQL,
                toTimestamp(receivedAt), errorCode(event), errorMessage(event), toTimestamp(receivedAt),
                commandId, currentAttempt);
    }

    private DeviceCommand findCommand(String commandId) {
        return deviceCommandMapper.selectOne(new LambdaQueryWrapper<DeviceCommand>()
                .eq(DeviceCommand::getCommandId, commandId));
    }

    /**
     * 状态落库后重读并推送看板，复用 REST 指令状态 DTO 保证口径一致；推送失败不影响主流程。
     */
    private void publishCommandStatus(String commandId, LocalDateTime changedAt) {
        try {
            DeviceCommand latest = findCommand(commandId);
            if (latest != null) {
                eventPublisher.publishEvent(new CommandStatusChangedEvent(toStatusResponse(latest), changedAt));
            }
        } catch (Exception e) {
            log.warn("推送指令状态到看板失败 commandId={}: {}", commandId, e.toString());
        }
    }

    private String errorCode(CommandAckEvent event) {
        return truncate(event.errorCode(), MAX_ERROR_CODE_LENGTH);
    }

    private String errorMessage(CommandAckEvent event) {
        return truncate(event.errorMessage(), MAX_ERROR_MESSAGE_LENGTH);
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }

    private BigDecimal normalizeValue(BigDecimal value) {
        if (value == null) {
            return null;
        }
        BigDecimal normalized = value.stripTrailingZeros();
        return normalized.scale() < 0 ? normalized.setScale(0) : normalized;
    }

    private LocalDateTime nowMillis() {
        return LocalDateTime.now(ZONE).truncatedTo(ChronoUnit.MILLIS);
    }

    private Timestamp toTimestamp(LocalDateTime value) {
        return value == null ? null : Timestamp.from(value.atZone(ZONE).toInstant());
    }

    private long toEpochMillis(LocalDateTime value) {
        return value.atZone(ZONE).toInstant().toEpochMilli();
    }
}
