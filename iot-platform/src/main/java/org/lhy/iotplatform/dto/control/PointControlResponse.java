package org.lhy.iotplatform.dto.control;

import java.math.BigDecimal;

public record PointControlResponse(
        String deviceId,
        String pointKey,
        BigDecimal value,
        String topic
) {
}
