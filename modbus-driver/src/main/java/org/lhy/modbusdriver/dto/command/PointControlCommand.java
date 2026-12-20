package org.lhy.modbusdriver.dto.command;

import java.math.BigDecimal;

public record PointControlCommand(
        String commandId,
        String pointKey,
        BigDecimal value,
        Integer attempt,
        Long issuedAt,
        Long expiresAt
) {
}
