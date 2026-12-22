package org.lhy.iotplatform.deadletter;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.entity.DeviceDataDeadLetter;
import org.lhy.iotplatform.mapper.DeviceDataDeadLetterMapper;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

/**
 * 基于 MySQL 的死信存储（主实现）。
 * <p>
 * 死信常在数据库异常时产生，若只写表则故障期间会丢死信，因此写表失败时
 * 降级追加到本地 JSONL（{@link JsonlDeadLetterStore}），保证数据不丢，
 * 事后可人工导回。整体仍遵守 {@link DeadLetterStore} 的尽力而为约定：
 * 任何异常都不向调用方抛出，避免二次冲击已处于故障态的入库链路。
 * <p>
 * 写入走唯一键 UPSERT：同一条数据重复失败只更新同一行，不新增死信，
 * 且不会改写已处于 RESOLVED / ABANDONED 终态的记录。
 */
@Slf4j
@Primary
@Component
@RequiredArgsConstructor
public class MysqlDeadLetterStore implements DeadLetterStore {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final int MAX_ERROR_LENGTH = 1024;

    private final DeviceDataDeadLetterMapper deadLetterMapper;
    private final JsonlDeadLetterStore fallback;

    @Override
    public void write(DeadLetterRecord record) {
        try {
            LocalDateTime now = LocalDateTime.now(ZONE).truncatedTo(ChronoUnit.MILLIS);
            DeviceDataDeadLetter row = toRow(record);
            deadLetterMapper.upsert(row, now);
            log.error("数据已写入死信表 deviceId={} pointKey={} eventTime={} attempts={} errorType={}",
                    row.getDeviceId(), row.getPointKey(), row.getEventTime(),
                    row.getAttempts(), row.getErrorType());
        } catch (Exception e) {
            log.error("死信写表失败，降级写入 JSONL deviceId={} receivedAt={}: {}",
                    record.deviceId(), record.receivedAt(), e.toString());
            fallback.write(record);
        }
    }

    private DeviceDataDeadLetter toRow(DeadLetterRecord record) {
        DeviceDataDeadLetter row = new DeviceDataDeadLetter();
        row.setDeviceId(record.deviceId());
        row.setPointKey(record.pointKey());
        row.setMetricValue(record.metricValue());
        row.setEventTime(resolveEventTime(record));
        row.setReceivedAt(record.receivedAt());
        row.setErrorType(record.errorType() == null
                ? DeadLetterErrorType.UNKNOWN.name() : record.errorType().name());
        row.setError(truncate(record.error()));
        row.setAttempts(Math.max(record.attempts(), 0));
        return row;
    }

    /**
     * 唯一键列不允许为 NULL：MySQL 唯一索引对 NULL 不去重，一旦 event_time 为空
     * 就会退化成"每次失败新增一行"，防循环失效。缺失时按接收时间兜底。
     */
    private LocalDateTime resolveEventTime(DeadLetterRecord record) {
        if (record.eventTime() != null) {
            return record.eventTime();
        }
        if (record.receivedAt() != null) {
            return record.receivedAt();
        }
        return LocalDateTime.now(ZONE).truncatedTo(ChronoUnit.MILLIS);
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() > MAX_ERROR_LENGTH ? value.substring(0, MAX_ERROR_LENGTH) : value;
    }
}