package org.lhy.iotplatform.dto.status;

import java.time.LocalDateTime;

public record CollectorStatusEvent(
        String collectorId,
        String status,
        String reason,
        long statusTimestamp,
        LocalDateTime receivedAt
) {
}
