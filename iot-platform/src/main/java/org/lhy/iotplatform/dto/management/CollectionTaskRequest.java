package org.lhy.iotplatform.dto.management;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CollectionTaskRequest(
        @NotBlank(message = "taskName 不能为空")
        @Size(max = 128, message = "taskName 长度不能超过 128")
        String taskName,

        @NotNull(message = "startAddress 不能为空")
        @Min(value = 0, message = "startAddress 不能小于 0")
        @Max(value = 65535, message = "startAddress 不能大于 65535")
        Integer startAddress,

        @NotNull(message = "registerCount 不能为空")
        @Min(value = 1, message = "registerCount 必须大于 0")
        @Max(value = 125, message = "registerCount 不能超过 125")
        Integer registerCount,

        @Min(value = 100, message = "pollIntervalMs 不能小于 100")
        Integer pollIntervalMs,

        Boolean enabled,

        @Size(max = 255, message = "description 长度不能超过 255")
        String description
) {
}
