package org.lhy.iotplatform.dto.security;

import jakarta.validation.constraints.NotNull;

import java.util.List;

public record AssignRolesRequest(
        @NotNull(message = "roleIds 不能为空")
        List<@NotNull(message = "roleIds 不能包含空值") Long> roleIds) {
}
