package org.lhy.modbusdriver.collector;

import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.PointConfig;

import java.util.Locale;
import java.util.Set;

public final class PointDecoder {

    private static final Set<String> BYTE_ORDERS = Set.of("ABCD", "CDAB", "BADC", "DCBA");

    private PointDecoder() {
    }

    public static double decode(int[] registers, int offset, PointConfig point) {
        if (registers == null || point == null) {
            throw new IllegalArgumentException("寄存器或点位为空");
        }
        String dataType = normalize(point.dataType());
        int expected = expectedRegisterCount(dataType);
        if (point.registerCount() != expected) {
            throw new IllegalArgumentException("点位 " + point.pointKey() + " 寄存器数量应为 " + expected);
        }
        if (offset < 0 || offset + expected > registers.length) {
            throw new IllegalArgumentException("点位 " + point.pointKey() + " 超出寄存器块范围");
        }

        double value;
        switch (dataType) {
            case "UINT16" -> value = registers[offset] & 0xFFFFL;
            case "INT16" -> value = (short) registers[offset];
            case "UINT32" -> value = combine32(registers[offset], registers[offset + 1], point.byteOrder());
            case "INT32" -> value = (int) combine32(registers[offset], registers[offset + 1], point.byteOrder());
            case "FLOAT32" -> {
                int bits = (int) combine32(registers[offset], registers[offset + 1], point.byteOrder());
                value = Float.intBitsToFloat(bits);
            }
            default -> throw new IllegalArgumentException("不支持的数据类型: " + point.dataType());
        }

        value = applyScale(value, point);
        if (!Double.isFinite(value)) {
            throw new IllegalArgumentException("点位 " + point.pointKey() + " 解码结果非有限数");
        }
        return value;
    }

    public static boolean supports(PointConfig point) {
        if (point == null || point.pointKey() == null || point.pointKey().isBlank()) {
            return false;
        }
        String dataType = normalize(point.dataType());
        int expected;
        try {
            expected = expectedRegisterCount(dataType);
        } catch (IllegalArgumentException e) {
            return false;
        }
        if (point.registerCount() != expected) {
            return false;
        }
        if (expected == 2 && !BYTE_ORDERS.contains(normalize(point.byteOrder()))) {
            return false;
        }
        return true;
    }

    public static int expectedRegisterCount(String dataType) {
        return switch (normalize(dataType)) {
            case "UINT16", "INT16" -> 1;
            case "UINT32", "INT32", "FLOAT32" -> 2;
            default -> throw new IllegalArgumentException("不支持的数据类型: " + dataType);
        };
    }

    private static long combine32(int register0, int register1, String byteOrder) {
        int high = register0 & 0xFFFF;
        int low = register1 & 0xFFFF;
        int word = switch (normalize(byteOrder)) {
            case "ABCD" -> (high << 16) | low;
            case "CDAB" -> (low << 16) | high;
            case "BADC" -> (swapBytes(high) << 16) | swapBytes(low);
            case "DCBA" -> (swapBytes(low) << 16) | swapBytes(high);
            default -> throw new IllegalArgumentException("不支持的字节序: " + byteOrder);
        };
        return word & 0xFFFFFFFFL;
    }

    private static int swapBytes(int value) {
        return ((value & 0xFF) << 8) | ((value >> 8) & 0xFF);
    }

    private static double applyScale(double value, PointConfig point) {
        double scale = point.scaleFactor() == null ? 1.0 : point.scaleFactor().doubleValue();
        double offset = point.valueOffset() == null ? 0.0 : point.valueOffset().doubleValue();
        return value * scale + offset;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
    }
}
