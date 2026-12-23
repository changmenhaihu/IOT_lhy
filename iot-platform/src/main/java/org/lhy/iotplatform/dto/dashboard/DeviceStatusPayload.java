package org.lhy.iotplatform.dto.dashboard;

import java.time.LocalDateTime;

/**
 * 设备在线状态翻转推送体，仅在 online 真正变化时下发，与状态历史表同源。
 */
public record DeviceStatusPayload(
        String deviceId,
        boolean online,
        Boolean reachable,
        String offlineReason,
        String collectorId,
        LocalDateTime changedAt) {
}