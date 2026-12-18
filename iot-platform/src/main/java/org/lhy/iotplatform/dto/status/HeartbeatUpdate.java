package org.lhy.iotplatform.dto.status;

import java.time.LocalDateTime;

public record HeartbeatUpdate(
        String deviceId,
        String collectorId,
        boolean reachable,
        LocalDateTime lastCollectSuccessAt,
        LocalDateTime receivedAt
) {
}
