package org.lhy.iotplatform.dto.control;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record PointControlRequest(
        @NotNull(message = "value 不能为空")
        BigDecimal value
) {
}
