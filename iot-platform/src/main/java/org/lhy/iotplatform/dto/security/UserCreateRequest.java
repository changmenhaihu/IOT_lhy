package org.lhy.iotplatform.dto.security;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record UserCreateRequest(
        @NotBlank(message = "username 不能为空")
        @Size(max = 50, message = "username 长度不能超过 50")
        @Pattern(regexp = "^[A-Za-z0-9_.-]+$", message = "username 只能包含字母、数字、下划线、点和短横线")
        String username,
        @NotBlank(message = "password 不能为空")
        @Size(min = 6, max = 64, message = "password 长度需在 6-64 之间")
        String password,
        @Size(max = 50, message = "nickname 长度不能超过 50")
        String nickname,
        @Size(max = 100, message = "email 长度不能超过 100")
        @Email(message = "email 格式不正确")
        String email) {
}
