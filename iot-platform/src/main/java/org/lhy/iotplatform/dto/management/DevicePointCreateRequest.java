package org.lhy.iotplatform.dto.management;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record DevicePointCreateRequest(
        @NotBlank(message = "pointKey 不能为空")
        @Size(max = 64, message = "pointKey 长度不能超过 64")
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "pointKey 只能包含字母、数字、下划线和短横线")
        String pointKey,

        @NotBlank(message = "pointName 不能为空")
        @Size(max = 128, message = "pointName 长度不能超过 128")
        String pointName,

        @NotNull(message = "registerAddress 不能为空")
        @Min(value = 0, message = "registerAddress 不能小于 0")
        @Max(value = 65535, message = "registerAddress 不能大于 65535")
        Integer registerAddress,

        @Min(value = 1, message = "registerCount 必须大于 0")
        @Max(value = 2, message = "registerCount 不能超过 2")
        Integer registerCount,

        @Size(max = 16, message = "dataType 长度不能超过 16")
        String dataType,

        @Size(max = 8, message = "byteOrder 长度不能超过 8")
        String byteOrder,

        @Digits(integer = 8, fraction = 4, message = "scaleFactor 整数最多 8 位、小数最多 4 位")
        BigDecimal scaleFactor,

        @Digits(integer = 8, fraction = 4, message = "valueOffset 整数最多 8 位、小数最多 4 位")
        BigDecimal valueOffset,

        @Size(max = 32, message = "unit 长度不能超过 32")
        String unit,

        Boolean writable,

        Boolean enabled
) {
}
