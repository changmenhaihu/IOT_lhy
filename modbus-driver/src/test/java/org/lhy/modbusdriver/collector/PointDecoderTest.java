package org.lhy.modbusdriver.collector;

import org.junit.jupiter.api.Test;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.PointConfig;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PointDecoderTest {

    @Test
    void decodesUnsignedAndSigned16Bit() {
        assertEquals(65535.0, PointDecoder.decode(new int[]{0xFFFF}, 0,
                point("v", 0, 1, "UINT16", "ABCD", null, null)), 0.0);
        assertEquals(-1.0, PointDecoder.decode(new int[]{0xFFFF}, 0,
                point("v", 0, 1, "INT16", "ABCD", null, null)), 0.0);
    }

    @Test
    void decodes32BitWithAllByteOrders() {
        PointConfig abcd = point("v", 0, 2, "UINT32", "ABCD", null, null);
        assertEquals(0x00010002L, PointDecoder.decode(new int[]{0x0001, 0x0002}, 0, abcd), 0.0);

        PointConfig cdab = point("v", 0, 2, "UINT32", "CDAB", null, null);
        assertEquals(0x00010002L, PointDecoder.decode(new int[]{0x0002, 0x0001}, 0, cdab), 0.0);

        PointConfig badc = point("v", 0, 2, "UINT32", "BADC", null, null);
        assertEquals(0x00010002L, PointDecoder.decode(new int[]{0x0100, 0x0200}, 0, badc), 0.0);

        PointConfig dcba = point("v", 0, 2, "UINT32", "DCBA", null, null);
        assertEquals(0x00010002L, PointDecoder.decode(new int[]{0x0200, 0x0100}, 0, dcba), 0.0);
    }

    @Test
    void decodesSigned32BitAndFloat32() {
        PointConfig int32 = point("v", 0, 2, "INT32", "ABCD", null, null);
        assertEquals(-1.0, PointDecoder.decode(new int[]{0xFFFF, 0xFFFF}, 0, int32), 0.0);

        PointConfig float32 = point("v", 0, 2, "FLOAT32", "ABCD", null, null);
        assertEquals(1.5f, PointDecoder.decode(new int[]{0x3FC0, 0x0000}, 0, float32), 0.0);
    }

    @Test
    void appliesScaleAndOffset() {
        PointConfig point = point("v", 0, 1, "UINT16", "ABCD", "0.1", "-5");
        assertEquals(5.0, PointDecoder.decode(new int[]{100}, 0, point), 1e-9);
        assertTrue(PointDecoder.supports(point));
    }

    @Test
    void rejectsInvalidConfiguration() {
        PointConfig unsupported = point("v", 0, 1, "BOOLEAN", "ABCD", null, null);
        assertFalse(PointDecoder.supports(unsupported));
        assertThrows(IllegalArgumentException.class,
                () -> PointDecoder.decode(new int[]{1}, 0, unsupported));

        PointConfig wrongCount = point("v", 0, 1, "UINT32", "ABCD", null, null);
        assertFalse(PointDecoder.supports(wrongCount));

        PointConfig badOrder = point("v", 0, 2, "UINT32", "XXXX", null, null);
        assertFalse(PointDecoder.supports(badOrder));
    }

    @Test
    void rejectsNonFiniteFloat() {
        PointConfig point = point("v", 0, 2, "FLOAT32", "ABCD", null, null);
        assertThrows(IllegalArgumentException.class,
                () -> PointDecoder.decode(new int[]{0x7FC0, 0x0000}, 0, point));
    }

    private static PointConfig point(String key, int address, int count, String dataType,
                                     String byteOrder, String scale, String offset) {
        return new PointConfig(
                key,
                address,
                count,
                dataType,
                byteOrder,
                scale == null ? null : new BigDecimal(scale),
                offset == null ? null : new BigDecimal(offset),
                true
        );
    }
}
