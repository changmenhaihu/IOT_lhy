package org.lhy.iotplatform.dto.deadletter;

import java.time.LocalDateTime;

/**
 * 死信详情。
 *
 * @param status         PENDING 待重放 / RESOLVED 已入库 / ABANDONED 已放弃
 * @param attempts       入库累计尝试次数
 * @param replayCount    人工重放次数，达上限后熔断
 * @param replayable     当前是否还可重放（PENDING 且未达上限）
 */
public record DeadLetterResponse(
        Long id,
        String deviceId,
        String pointKey,
        Double metricValue,
        LocalDateTime eventTime,
        LocalDateTime receivedAt,
        String errorType,
        String error,
        int attempts,
        String status,
        int replayCount,
        boolean replayable,
        String lastError,
        LocalDateTime lastReplayedAt,
        LocalDateTime resolvedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}