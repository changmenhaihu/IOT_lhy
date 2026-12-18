package org.lhy.iotplatform.dto.security;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record PermissionRequest(
        @NotBlank(message = "permKey 不能为空")
        @Size(max = 100, message = "permKey 长度不能超过 100")
        String permKey,
        @NotBlank(message = "permName 不能为空")
        @Size(max = 100, message = "permName 长度不能超过 100")
        String permName,
        @Min(value = 0, message = "status 只能为 0 或 1")
        @Max(value = 1, message = "status 只能为 0 或 1")
        Integer status) {
}
