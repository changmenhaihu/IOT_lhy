package org.lhy.modbusdriver.dto.command;

import java.math.BigDecimal;

public record PointControlCommand(
        String pointKey,
        BigDecimal value
) {
}
