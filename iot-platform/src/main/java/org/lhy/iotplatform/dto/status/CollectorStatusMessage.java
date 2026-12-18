package org.lhy.iotplatform.dto.status;

public record CollectorStatusMessage(
        String collectorId,
        String status,
        String reason,
        Long timestamp
) {
}
