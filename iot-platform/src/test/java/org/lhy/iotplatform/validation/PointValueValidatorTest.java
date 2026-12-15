package org.lhy.iotplatform.validation;

import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.entity.DevicePoint;
import org.lhy.iotplatform.exception.ApiException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PointValueValidatorTest {

    @Test
    void acceptsIntegerBoundaries() {
        DevicePoint uint16 = point("UINT16", 1, "ABCD", null, null);
        assertValid(uint16, "0");
        assertValid(uint16, "65535");
        assertBadRequest(uint16, "-1", "控制值超出 UINT16 范围");
        assertBadRequest(uint16, "65536", "控制值超出 UINT16 范围");

        DevicePoint int16 = point("INT16", 1, "ABCD", null, null);
        assertValid(int16, "-32768");
        assertValid(int16, "32767");
        assertBadRequest(int16, "-32769", "控制值超出 INT16 范围");
        assertBadRequest(int16, "32768", "控制值超出 INT16 范围");

        DevicePoint uint32 = point("UINT32", 2, "ABCD", null, null);
        assertValid(uint32, "0");
        assertValid(uint32, "4294967295");
        assertBadRequest(uint32, "-1", "控制值超出 UINT32 范围");
        assertBadRequest(uint32, "4294967296", "控制值超出 UINT32 范围");

        DevicePoint int32 = point("INT32", 2, "ABCD", null, null);
        assertValid(int32, "-2147483648");
        assertValid(int32, "2147483647");
        assertBadRequest(int32, "-2147483649", "控制值超出 INT32 范围");
        assertBadRequest(int32, "2147483648", "控制值超出 INT32 范围");
    }

    @Test
    void appliesScaleAndOffsetWhenValidating() {
        DevicePoint point = point("UINT16", 1, "ABCD", "0.1", "-5");
        assertValid(point, "5");
        assertValid(point, "0");
        assertValid(point, "6548.5");
        assertBadRequest(point, "5.05", "控制值按缩放系数换算后不是整数");
        assertBadRequest(point, "6548.6", "控制值超出 UINT16 范围");

        DevicePoint int16 = point("INT16", 1, "ABCD", "0.5", "10");
        assertValid(int16, "1.5");
        assertBadRequest(int16, "1.3", "控制值按缩放系数换算后不是整数");
    }

    @Test
    void rejectsNonIntegerConversions() {
        DevicePoint point = point("UINT16", 1, "ABCD", null, null);
        assertBadRequest(point, "1.5", "控制值按缩放系数换算后不是整数");
        assertValid(point, "1.0");

        DevicePoint nonTerminating = point("UINT16", 1, "ABCD", "3", null);
        assertBadRequest(nonTerminating, "1", "控制值按缩放系数换算后不是整数");
    }

    @Test
    void validatesFloat32() {
        DevicePoint point = point("FLOAT32", 2, "CDAB", null, null);
        assertValid(point, "12.5");
        assertValid(point, "-1000.25");
        assertBadRequest(point, "1e100", "控制值超出 FLOAT32 范围");

        DevicePoint scaled = point("FLOAT32", 2, "DCBA", "0.1", "-2");
        assertValid(scaled, "1.5");
        assertValid(scaled, "2");
    }

    @Test
    void rejectsInvalidPointConfiguration() {
        assertConflict(point("BOOLEAN", 1, "ABCD", null, null), "1",
                "点位 v 不支持的数据类型: BOOLEAN");
        assertConflict(point("UINT32", 1, "ABCD", null, null), "1",
                "点位 v 寄存器数量应为 2");
        assertConflict(point("UINT32", 2, "XXXX", null, null), "1",
                "点位 v 不支持的字节序: XXXX");
        assertConflict(point("UINT16", 1, "ABCD", "0", null), "1",
                "点位 v 缩放系数不能为 0");
    }

    @Test
    void normalizesDataTypeAndByteOrder() {
        assertValid(point("uint16", 1, "ABCD", null, null), "100");
        assertValid(point("uint32", 2, "cdab", null, null), "100");
    }

    @Test
    void rejectsNullValue() {
        DevicePoint point = point("UINT16", 1, "ABCD", null, null);
        ApiException ex = assertThrows(ApiException.class,
                () -> PointValueValidator.validate(point, null));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals("控制值不能为空", ex.getMessage());
    }

    private static void assertValid(DevicePoint point, String value) {
        assertDoesNotThrow(() -> PointValueValidator.validate(point, new BigDecimal(value)));
    }

    private static void assertBadRequest(DevicePoint point, String value, String message) {
        ApiException ex = assertThrows(ApiException.class,
                () -> PointValueValidator.validate(point, new BigDecimal(value)));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatus());
        assertEquals(message, ex.getMessage());
    }

    private static void assertConflict(DevicePoint point, String value, String message) {
        ApiException ex = assertThrows(ApiException.class,
                () -> PointValueValidator.validate(point, new BigDecimal(value)));
        assertEquals(HttpStatus.CONFLICT, ex.getStatus());
        assertEquals(message, ex.getMessage());
    }

    private static DevicePoint point(String dataType, int count, String byteOrder,
                                     String scale, String offset) {
        DevicePoint point = new DevicePoint();
        point.setPointKey("v");
        point.setRegisterAddress(0);
        point.setRegisterCount(count);
        point.setDataType(dataType);
        point.setByteOrder(byteOrder);
        point.setScaleFactor(scale == null ? null : new BigDecimal(scale));
        point.setValueOffset(offset == null ? null : new BigDecimal(offset));
        return point;
    }
}
