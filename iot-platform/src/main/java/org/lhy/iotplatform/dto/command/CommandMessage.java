package org.lhy.iotplatform.dto.command;

import java.math.BigDecimal;

public record CommandMessage(
        String commandId,
        String pointKey,
        BigDecimal value,
        int attempt,
        long issuedAt,
        long expiresAt
) {
}
