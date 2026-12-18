package org.lhy.iotplatform.dto.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RoleRequest(
        @NotBlank(message = "roleName 不能为空")
        @Size(max = 50, message = "roleName 长度不能超过 50")
        String roleName,
        @NotBlank(message = "roleKey 不能为空")
        @Size(max = 50, message = "roleKey 长度不能超过 50")
        @Pattern(regexp = "^[A-Za-z0-9_:-]+$", message = "roleKey 只能包含字母、数字、下划线、冒号和短横线")
        String roleKey) {
}
