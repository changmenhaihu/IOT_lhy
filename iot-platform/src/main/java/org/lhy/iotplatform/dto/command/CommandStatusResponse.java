package org.lhy.iotplatform.dto.command;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record CommandStatusResponse(
        String commandId,
        String deviceId,
        String pointKey,
        BigDecimal value,
        String status,
        int attempt,
        int maxAttempts,
        String errorCode,
        String errorMessage,
        boolean lateAck,
        LocalDateTime createdAt,
        LocalDateTime lastSentAt,
        LocalDateTime ackedAt,
        LocalDateTime timeoutAt
) {
}
