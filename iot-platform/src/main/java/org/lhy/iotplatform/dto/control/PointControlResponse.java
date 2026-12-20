package org.lhy.iotplatform.dto.control;

import java.math.BigDecimal;

public record PointControlResponse(
        String commandId,
        String deviceId,
        String pointKey,
        BigDecimal value,
        String status,
        int attempt,
        String topic
) {
}
