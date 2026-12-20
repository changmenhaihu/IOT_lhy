package org.lhy.iotplatform.dto.command;

public record CommandAckMessage(
        String commandId,
        String deviceId,
        String status,
        String errorCode,
        String errorMessage,
        Boolean retryable,
        Integer attempt,
        String collectorId,
        Long timestamp
) {
}
