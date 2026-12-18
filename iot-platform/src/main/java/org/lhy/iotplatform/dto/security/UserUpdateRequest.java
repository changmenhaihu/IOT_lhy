package org.lhy.iotplatform.dto.security;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

public record UserUpdateRequest(
        @Size(max = 50, message = "nickname 长度不能超过 50")
        String nickname,
        @Size(max = 100, message = "email 长度不能超过 100")
        @Email(message = "email 格式不正确")
        String email,
        @Min(value = 0, message = "status 只能为 0 或 1")
        @Max(value = 1, message = "status 只能为 0 或 1")
        Integer status) {
}
