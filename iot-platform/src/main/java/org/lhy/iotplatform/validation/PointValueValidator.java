package org.lhy.iotplatform.validation;

import org.lhy.iotplatform.entity.DevicePoint;
import org.lhy.iotplatform.exception.ApiException;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Locale;
import java.util.Set;

public final class PointValueValidator {

    private static final Set<String> BYTE_ORDERS = Set.of("ABCD", "CDAB", "BADC", "DCBA");
    private static final BigDecimal UINT16_MAX = BigDecimal.valueOf(0xFFFFL);
    private static final BigDecimal INT16_MIN = BigDecimal.valueOf(Short.MIN_VALUE);
    private static final BigDecimal INT16_MAX = BigDecimal.valueOf(Short.MAX_VALUE);
    private static final BigDecimal UINT32_MAX = BigDecimal.valueOf(0xFFFFFFFFL);
    private static final BigDecimal INT32_MIN = BigDecimal.valueOf(Integer.MIN_VALUE);
    private static final BigDecimal INT32_MAX = BigDecimal.valueOf(Integer.MAX_VALUE);

    private PointValueValidator() {
    }

    public static void validate(DevicePoint point, BigDecimal value) {
        if (point == null) {
            throw ApiException.conflict("点位配置为空");
        }
        String pointKey = point.getPointKey();
        String dataType = normalize(point.getDataType());
        int expectedCount = switch (dataType) {
            case "UINT16", "INT16" -> 1;
            case "UINT32", "INT32", "FLOAT32" -> 2;
            default -> throw ApiException.conflict(
                    "点位 " + pointKey + " 不支持的数据类型: " + point.getDataType());
        };
        if (point.getRegisterCount() == null || point.getRegisterCount() != expectedCount) {
            throw ApiException.conflict("点位 " + pointKey + " 寄存器数量应为 " + expectedCount);
        }
        if (expectedCount == 2 && !BYTE_ORDERS.contains(normalize(point.getByteOrder()))) {
            throw ApiException.conflict(
                    "点位 " + pointKey + " 不支持的字节序: " + point.getByteOrder());
        }
        BigDecimal scale = point.getScaleFactor() == null ? BigDecimal.ONE : point.getScaleFactor();
        if (scale.signum() == 0) {
            throw ApiException.conflict("点位 " + pointKey + " 缩放系数不能为 0");
        }
        BigDecimal offset = point.getValueOffset() == null ? BigDecimal.ZERO : point.getValueOffset();

        if (value == null) {
            throw ApiException.badRequest("控制值不能为空");
        }

        switch (dataType) {
            case "UINT16" -> validateRange(toRawInteger(value, offset, scale),
                    BigDecimal.ZERO, UINT16_MAX, dataType);
            case "INT16" -> validateRange(toRawInteger(value, offset, scale),
                    INT16_MIN, INT16_MAX, dataType);
            case "UINT32" -> validateRange(toRawInteger(value, offset, scale),
                    BigDecimal.ZERO, UINT32_MAX, dataType);
            case "INT32" -> validateRange(toRawInteger(value, offset, scale),
                    INT32_MIN, INT32_MAX, dataType);
            case "FLOAT32" -> validateFloat32(value, offset, scale);
            default -> throw ApiException.conflict(
                    "点位 " + pointKey + " 不支持的数据类型: " + point.getDataType());
        }
    }

    private static BigDecimal toRawInteger(BigDecimal value, BigDecimal offset, BigDecimal scale) {
        BigDecimal raw;
        try {
            raw = value.subtract(offset).divide(scale);
        } catch (ArithmeticException e) {
            throw ApiException.badRequest("控制值按缩放系数换算后不是整数");
        }
        BigDecimal normalized = raw.stripTrailingZeros();
        if (normalized.scale() > 0) {
            throw ApiException.badRequest("控制值按缩放系数换算后不是整数");
        }
        return normalized;
    }

    private static void validateRange(BigDecimal raw, BigDecimal min, BigDecimal max, String dataType) {
        if (raw.compareTo(min) < 0 || raw.compareTo(max) > 0) {
            throw ApiException.badRequest("控制值超出 " + dataType + " 范围");
        }
    }

    private static void validateFloat32(BigDecimal value, BigDecimal offset, BigDecimal scale) {
        double raw = value.subtract(offset).divide(scale, MathContext.DECIMAL128).doubleValue();
        if (!Double.isFinite(raw) || !Float.isFinite((float) raw)) {
            throw ApiException.badRequest("控制值超出 FLOAT32 范围");
        }
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }
}
