package org.lhy.iotplatform.dto.command;

import java.time.LocalDateTime;

public record CommandAckEvent(
        String commandId,
        String deviceId,
        String status,
        String errorCode,
        String errorMessage,
        boolean retryable,
        int attempt,
        String collectorId,
        LocalDateTime receivedAt
) {
}
