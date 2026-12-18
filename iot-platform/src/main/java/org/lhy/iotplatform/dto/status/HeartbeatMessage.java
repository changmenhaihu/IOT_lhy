package org.lhy.iotplatform.dto.status;

public record HeartbeatMessage(
        String deviceId,
        String collectorId,
        Long timestamp,
        Boolean modbusReachable,
        Long lastCollectSuccessAt
) {
}
