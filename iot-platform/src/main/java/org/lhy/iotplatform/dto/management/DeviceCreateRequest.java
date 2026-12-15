package org.lhy.iotplatform.dto.management;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record DeviceCreateRequest(
        @NotBlank(message = "deviceId 不能为空")
        @Size(max = 64, message = "deviceId 长度不能超过 64")
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "deviceId 只能包含字母、数字、下划线和短横线")
        String deviceId,

        @NotBlank(message = "deviceName 不能为空")
        @Size(max = 128, message = "deviceName 长度不能超过 128")
        String deviceName,

        @Size(max = 32, message = "protocol 长度不能超过 32")
        String protocol,

        @NotBlank(message = "host 不能为空")
        @Size(max = 128, message = "host 长度不能超过 128")
        String host,

        @Min(value = 1, message = "port 必须在 1-65535 之间")
        @Max(value = 65535, message = "port 必须在 1-65535 之间")
        Integer port,

        @Min(value = 0, message = "slaveId 必须在 0-255 之间")
        @Max(value = 255, message = "slaveId 必须在 0-255 之间")
        Integer slaveId,

        Boolean enabled,

        @Size(max = 255, message = "description 长度不能超过 255")
        String description
) {
}
