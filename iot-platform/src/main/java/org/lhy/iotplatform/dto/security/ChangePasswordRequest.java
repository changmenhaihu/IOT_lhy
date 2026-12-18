package org.lhy.iotplatform.dto.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChangePasswordRequest(
        @NotBlank(message = "oldPassword 不能为空")
        String oldPassword,
        @NotBlank(message = "newPassword 不能为空")
        @Size(min = 6, max = 64, message = "newPassword 长度需在 6-64 之间")
        String newPassword,
        @NotBlank(message = "confirmPassword 不能为空")
        String confirmPassword) {
}
