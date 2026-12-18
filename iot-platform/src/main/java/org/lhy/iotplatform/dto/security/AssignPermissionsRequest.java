package org.lhy.iotplatform.dto.security;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public record AssignPermissionsRequest(
        @NotNull(message = "permIds 不能为空")
        List<@NotNull(message = "permIds 不能包含空值") Long> permIds) {
}
