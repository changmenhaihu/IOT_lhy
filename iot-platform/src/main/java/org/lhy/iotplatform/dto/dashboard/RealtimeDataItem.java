package org.lhy.iotplatform.dto.dashboard;

import java.time.LocalDateTime;

/**
 * 看板实时数据点，字段与 REST 历史数据口径一致，value 为点位数值。
 */
public record RealtimeDataItem(
        String deviceId,
        String pointKey,
        Double value,
        LocalDateTime eventTime,
        LocalDateTime receivedAt) {
}