package org.lhy.modbusdriver.collector;

import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.PointConfig;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Locale;

public final class PointEncoder {

    private static final BigDecimal UINT16_MAX = BigDecimal.valueOf(0xFFFFL);
    private static final BigDecimal INT16_MIN = BigDecimal.valueOf(Short.MIN_VALUE);
    private static final BigDecimal INT16_MAX = BigDecimal.valueOf(Short.MAX_VALUE);
    private static final BigDecimal UINT32_MAX = BigDecimal.valueOf(0xFFFFFFFFL);
    private static final BigDecimal INT32_MIN = BigDecimal.valueOf(Integer.MIN_VALUE);
    private static final BigDecimal INT32_MAX = BigDecimal.valueOf(Integer.MAX_VALUE);

    private PointEncoder() {
    }

    public static int[] encode(BigDecimal value, PointConfig point) {
        if (value == null || point == null) {
            throw new IllegalArgumentException("控制值或点位为空");
        }
        String dataType = normalize(point.dataType());
        int expected = PointDecoder.expectedRegisterCount(dataType);
        if (point.registerCount() != expected) {
            throw new IllegalArgumentException("点位 " + point.pointKey() + " 寄存器数量应为 " + expected);
        }
        BigDecimal scale = point.scaleFactor() == null ? BigDecimal.ONE : point.scaleFactor();
        if (scale.signum() == 0) {
            throw new IllegalArgumentException("点位 " + point.pointKey() + " 缩放系数不能为 0");
        }
        BigDecimal offset = point.valueOffset() == null ? BigDecimal.ZERO : point.valueOffset();

        return switch (dataType) {
            case "UINT16" -> new int[]{toInt(toRawInteger(value, offset, scale), BigDecimal.ZERO, UINT16_MAX, "UINT16")};
            case "INT16" -> new int[]{
                    toInt(toRawInteger(value, offset, scale), INT16_MIN, INT16_MAX, "INT16") & 0xFFFF};
            case "UINT32" -> split32(toUnsigned32(value, offset, scale), point.byteOrder());
            case "INT32" -> split32(
                    toInt(toRawInteger(value, offset, scale), INT32_MIN, INT32_MAX, "INT32"),
                    point.byteOrder());
            case "FLOAT32" -> split32(toFloatBits(value, offset, scale), point.byteOrder());
            default -> throw new IllegalArgumentException("不支持的数据类型: " + point.dataType());
        };
    }

    private static BigDecimal toRawInteger(BigDecimal value, BigDecimal offset, BigDecimal scale) {
        BigDecimal raw;
        try {
            raw = value.subtract(offset).divide(scale);
        } catch (ArithmeticException e) {
            throw new IllegalArgumentException("控制值按缩放系数换算后不是整数");
        }
        BigDecimal normalized = raw.stripTrailingZeros();
        if (normalized.scale() > 0) {
            throw new IllegalArgumentException("控制值按缩放系数换算后不是整数");
        }
        return normalized;
    }

    private static int toInt(BigDecimal raw, BigDecimal min, BigDecimal max, String dataType) {
        if (raw.compareTo(min) < 0 || raw.compareTo(max) > 0) {
            throw new IllegalArgumentException("控制值超出 " + dataType + " 范围");
        }
        return (int) raw.longValueExact();
    }

    private static int toUnsigned32(BigDecimal value, BigDecimal offset, BigDecimal scale) {
        BigDecimal raw = toRawInteger(value, offset, scale);
        if (raw.compareTo(BigDecimal.ZERO) < 0 || raw.compareTo(UINT32_MAX) > 0) {
            throw new IllegalArgumentException("控制值超出 UINT32 范围");
        }
        return (int) raw.longValueExact();
    }

    private static int toFloatBits(BigDecimal value, BigDecimal offset, BigDecimal scale) {
        double raw = value.subtract(offset).divide(scale, MathContext.DECIMAL128).doubleValue();
        if (!Double.isFinite(raw)) {
            throw new IllegalArgumentException("控制值超出 FLOAT32 范围");
        }
        float result = (float) raw;
        if (!Float.isFinite(result)) {
            throw new IllegalArgumentException("控制值超出 FLOAT32 范围");
        }
        return Float.floatToIntBits(result);
    }

    private static int[] split32(int bits, String byteOrder) {
        int high = (bits >>> 16) & 0xFFFF;
        int low = bits & 0xFFFF;
        return switch (normalize(byteOrder)) {
            case "ABCD" -> new int[]{high, low};
            case "CDAB" -> new int[]{low, high};
            case "BADC" -> new int[]{swapBytes(high), swapBytes(low)};
            case "DCBA" -> new int[]{swapBytes(low), swapBytes(high)};
            default -> throw new IllegalArgumentException("不支持的字节序: " + byteOrder);
        };
    }

    private static int swapBytes(int value) {
        return ((value & 0xFF) << 8) | ((value >> 8) & 0xFF);
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }
}
