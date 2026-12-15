package org.lhy.modbusdriver.collector;

import org.junit.jupiter.api.Test;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.PointConfig;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PointEncoderTest {

    @Test
    void encodesIntegerTypesAndRoundTrips() {
        PointConfig uint16 = point("v", 1, "UINT16", "ABCD", null, null);
        int[] registers = PointEncoder.encode(new BigDecimal("65535"), uint16);
        assertArrayEquals(new int[]{0xFFFF}, registers);
        assertEquals(65535.0, PointDecoder.decode(registers, 0, uint16), 0.0);

        PointConfig int16 = point("v", 1, "INT16", "ABCD", null, null);
        registers = PointEncoder.encode(new BigDecimal("-123"), int16);
        assertArrayEquals(new int[]{65413}, registers);
        assertEquals(-123.0, PointDecoder.decode(registers, 0, int16), 0.0);

        PointConfig int32 = point("v", 2, "INT32", "ABCD", null, null);
        registers = PointEncoder.encode(new BigDecimal("-123456"), int32);
        assertEquals(-123456.0, PointDecoder.decode(registers, 0, int32), 0.0);
    }

    @Test
    void encodes32BitWithAllByteOrders() {
        long value = 0x12345678L;
        assertArrayEquals(new int[]{0x1234, 0x5678},
                PointEncoder.encode(BigDecimal.valueOf(value), point("v", 2, "UINT32", "ABCD", null, null)));
        assertArrayEquals(new int[]{0x5678, 0x1234},
                PointEncoder.encode(BigDecimal.valueOf(value), point("v", 2, "UINT32", "CDAB", null, null)));
        assertArrayEquals(new int[]{0x3412, 0x7856},
                PointEncoder.encode(BigDecimal.valueOf(value), point("v", 2, "UINT32", "BADC", null, null)));
        assertArrayEquals(new int[]{0x7856, 0x3412},
                PointEncoder.encode(BigDecimal.valueOf(value), point("v", 2, "UINT32", "DCBA", null, null)));

        for (String order : new String[]{"ABCD", "CDAB", "BADC", "DCBA"}) {
            PointConfig config = point("v", 2, "UINT32", order, null, null);
            int[] registers = PointEncoder.encode(BigDecimal.valueOf(value), config);
            assertEquals(value, (long) PointDecoder.decode(registers, 0, config), 0.0);
        }
    }

    @Test
    void appliesScaleAndOffsetWhenEncoding() {
        PointConfig point = point("v", 1, "UINT16", "ABCD", "0.1", "-5");
        int[] registers = PointEncoder.encode(new BigDecimal("5"), point);
        assertArrayEquals(new int[]{100}, registers);
        assertEquals(5.0, PointDecoder.decode(registers, 0, point), 1e-9);

        PointConfig int16 = point("v", 1, "INT16", "ABCD", "0.5", "10");
        registers = PointEncoder.encode(new BigDecimal("1.5"), int16);
        assertEquals(1.5, PointDecoder.decode(registers, 0, int16), 1e-9);
    }

    @Test
    void encodesFloat32AndRoundTrips() {
        PointConfig point = point("v", 2, "FLOAT32", "CDAB", null, null);
        int[] registers = PointEncoder.encode(new BigDecimal("12.5"), point);
        assertEquals(12.5, PointDecoder.decode(registers, 0, point), 1e-6);

        PointConfig scaled = point("v", 2, "FLOAT32", "DCBA", "0.1", "-2");
        registers = PointEncoder.encode(new BigDecimal("1.5"), scaled);
        assertEquals(1.5, PointDecoder.decode(registers, 0, scaled), 1e-5);
    }

    @Test
    void rejectsInvalidValues() {
        PointConfig uint16 = point("v", 1, "UINT16", "ABCD", null, null);
        assertThrows(IllegalArgumentException.class, () -> PointEncoder.encode(new BigDecimal("-1"), uint16));
        assertThrows(IllegalArgumentException.class, () -> PointEncoder.encode(new BigDecimal("65536"), uint16));
        assertThrows(IllegalArgumentException.class, () -> PointEncoder.encode(new BigDecimal("1.5"), uint16));

        PointConfig nonTerminating = point("v", 1, "UINT16", "ABCD", "3", null);
        assertThrows(IllegalArgumentException.class, () -> PointEncoder.encode(BigDecimal.ONE, nonTerminating));

        PointConfig zeroScale = point("v", 1, "UINT16", "ABCD", "0", null);
        assertThrows(IllegalArgumentException.class, () -> PointEncoder.encode(BigDecimal.ONE, zeroScale));

        PointConfig float32 = point("v", 2, "FLOAT32", "ABCD", null, null);
        assertThrows(IllegalArgumentException.class,
                () -> PointEncoder.encode(new BigDecimal("1e100"), float32));
    }

    private static PointConfig point(String key, int count, String dataType,
                                     String byteOrder, String scale, String offset) {
        return new PointConfig(
                key,
                0,
                count,
                dataType,
                byteOrder,
                scale == null ? null : new BigDecimal(scale),
                offset == null ? null : new BigDecimal(offset),
                true
        );
    }
}
