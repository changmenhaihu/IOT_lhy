package org.lhy.iotplatform.ingest;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.lhy.iotplatform.entity.DeviceData;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IngestMessageValidatorTest {

    @Mock
    private IngestDeviceRegistry deviceRegistry;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void rejectsInvalidJsonWithoutRegistryLookup() {
        IngestMessageValidator validator = validator();

        for (String payload : new String[]{"{bad", "", "  ", "null", null}) {
            IngestValidationResult result = validator.validate("sim-01", payload);
            assertFalse(result.accepted());
            assertEquals(IngestRejectionReason.INVALID_JSON, result.reason());
            assertEquals("sim-01", result.topicDeviceId());
            assertNull(result.data());
        }
        verifyNoInteractions(deviceRegistry);
    }

    @Test
    void rejectsMissingOrBlankDeviceId() {
        IngestMessageValidator validator = validator();

        IngestValidationResult missing = validator.validate("sim-01",
                "{\"pointKey\":\"value\",\"value\":1}");
        assertEquals(IngestRejectionReason.INVALID_DEVICE_ID, missing.reason());

        IngestValidationResult blank = validator.validate("sim-01",
                "{\"deviceId\":\"   \",\"pointKey\":\"value\",\"value\":1}");
        assertEquals(IngestRejectionReason.INVALID_DEVICE_ID, blank.reason());
        verifyNoInteractions(deviceRegistry);
    }

    @Test
    void rejectsTopicPayloadMismatch() {
        IngestMessageValidator validator = validator();

        IngestValidationResult mismatch = validator.validate("sim-01",
                "{\"deviceId\":\"sim-02\",\"pointKey\":\"value\",\"value\":1}");
        assertFalse(mismatch.accepted());
        assertEquals(IngestRejectionReason.DEVICE_MISMATCH, mismatch.reason());
        assertEquals("sim-01", mismatch.topicDeviceId());
        assertEquals("sim-02", mismatch.deviceId());
        assertEquals("value", mismatch.pointKey());
        assertEquals(1.0, mismatch.metricValue());

        IngestValidationResult noTopic = validator.validate(null,
                "{\"deviceId\":\"sim-01\",\"pointKey\":\"value\",\"value\":1}");
        assertEquals(IngestRejectionReason.DEVICE_MISMATCH, noTopic.reason());
        verifyNoInteractions(deviceRegistry);
    }

    @Test
    void defaultsMissingPointKeyToValueAndAccepts() {
        when(deviceRegistry.check("sim-01", "value")).thenReturn(Optional.empty());
        IngestMessageValidator validator = validator();

        IngestValidationResult result = validator.validate("sim-01",
                "{\"deviceId\":\"sim-01\",\"value\":12.5}");

        assertTrue(result.accepted());
        assertNull(result.reason());
        assertEquals("sim-01", result.topicDeviceId());
        DeviceData data = result.data();
        assertNotNull(data);
        assertEquals("sim-01", data.getDeviceId());
        assertEquals("value", data.getPointKey());
        assertEquals(12.5, data.getMetricValue());
        assertNotNull(data.getReceivedAt());
    }

    @Test
    void trimsDeviceIdAndPointKeyBeforeLookup() {
        when(deviceRegistry.check("sim-01", "temp")).thenReturn(Optional.empty());
        IngestMessageValidator validator = validator();

        IngestValidationResult result = validator.validate("sim-01",
                "{\"deviceId\":\" sim-01 \",\"pointKey\":\" temp \",\"value\":2}");

        assertTrue(result.accepted());
        assertEquals("sim-01", result.data().getDeviceId());
        assertEquals("temp", result.data().getPointKey());
    }

    @Test
    void rejectsMissingOrNullValueBeforeRegistryLookup() {
        IngestMessageValidator validator = validator();

        IngestValidationResult missing = validator.validate("sim-01",
                "{\"deviceId\":\"sim-01\",\"pointKey\":\"value\"}");
        assertFalse(missing.accepted());
        assertEquals(IngestRejectionReason.VALUE_MISSING, missing.reason());
        assertNull(missing.metricValue());

        IngestValidationResult explicitNull = validator.validate("sim-01",
                "{\"deviceId\":\"sim-01\",\"pointKey\":\"value\",\"value\":null}");
        assertFalse(explicitNull.accepted());
        assertEquals(IngestRejectionReason.VALUE_MISSING, explicitNull.reason());
        assertNull(explicitNull.metricValue());

        verifyNoInteractions(deviceRegistry);
    }

    @Test
    void rejectsNonFiniteValueBeforeRegistryLookup() {
        IngestMessageValidator validator = validator();

        IngestValidationResult positive = validator.validate("sim-01",
                "{\"deviceId\":\"sim-01\",\"pointKey\":\"value\",\"value\":1e999}");
        assertFalse(positive.accepted());
        assertEquals(IngestRejectionReason.VALUE_NOT_FINITE, positive.reason());
        assertTrue(Double.isInfinite(positive.metricValue()));

        IngestValidationResult negative = validator.validate("sim-01",
                "{\"deviceId\":\"sim-01\",\"pointKey\":\"value\",\"value\":-1e999}");
        assertFalse(negative.accepted());
        assertEquals(IngestRejectionReason.VALUE_NOT_FINITE, negative.reason());
        assertTrue(Double.isInfinite(negative.metricValue()));

        verifyNoInteractions(deviceRegistry);
    }

    @Test
    void nanLiteralIsRejectedAsInvalidJson() {
        IngestMessageValidator validator = validator();

        IngestValidationResult result = validator.validate("sim-01",
                "{\"deviceId\":\"sim-01\",\"pointKey\":\"value\",\"value\":NaN}");
        assertFalse(result.accepted());
        assertEquals(IngestRejectionReason.INVALID_JSON, result.reason());

        verifyNoInteractions(deviceRegistry);
    }

    @Test
    void acceptsZeroValueAsValid() {
        when(deviceRegistry.check("sim-01", "value")).thenReturn(Optional.empty());
        IngestMessageValidator validator = validator();

        IngestValidationResult result = validator.validate("sim-01",
                "{\"deviceId\":\"sim-01\",\"pointKey\":\"value\",\"value\":0}");

        assertTrue(result.accepted());
        assertEquals(0.0, result.metricValue());
        assertEquals(0.0, result.data().getMetricValue());
    }

    @Test
    void parsesEventTimeWhenPresent() {
        when(deviceRegistry.check("sim-01", "value")).thenReturn(Optional.empty());
        IngestMessageValidator validator = validator();

        IngestValidationResult result = validator.validate("sim-01",
                "{\"deviceId\":\"sim-01\",\"pointKey\":\"value\",\"value\":5,\"eventTime\":\"2026-12-21T12:34:56.789Z\"}");

        assertTrue(result.accepted());
        assertNotNull(result.data().getEventTime());
        assertEquals("2026-12-21T12:34:56.789Z",
                result.data().getEventTime().atZone(java.time.ZoneId.of("Asia/Shanghai"))
                        .toInstant().toString());
    }

    @Test
    void fallsBackEventTimeToReceivedAtWhenMissingOrInvalid() {
        when(deviceRegistry.check("sim-01", "value")).thenReturn(Optional.empty());
        IngestMessageValidator validator = validator();

        IngestValidationResult missing = validator.validate("sim-01",
                "{\"deviceId\":\"sim-01\",\"pointKey\":\"value\",\"value\":5}");
        assertTrue(missing.accepted());
        assertEquals(missing.data().getReceivedAt(), missing.data().getEventTime());

        IngestValidationResult invalid = validator.validate("sim-01",
                "{\"deviceId\":\"sim-01\",\"pointKey\":\"value\",\"value\":5,\"eventTime\":\"not-a-time\"}");
        assertTrue(invalid.accepted());
        assertEquals(invalid.data().getReceivedAt(), invalid.data().getEventTime());
    }

    @Test
    void forwardsRegistryRejectionsWithMetadata() {
        when(deviceRegistry.check("sim-01", "nope"))
                .thenReturn(Optional.of(IngestRejectionReason.UNKNOWN_POINT));
        IngestMessageValidator validator = validator();

        IngestValidationResult result = validator.validate("sim-01",
                "{\"deviceId\":\"sim-01\",\"pointKey\":\"nope\",\"value\":3}");

        assertFalse(result.accepted());
        assertEquals(IngestRejectionReason.UNKNOWN_POINT, result.reason());
        assertEquals("sim-01", result.deviceId());
        assertEquals("nope", result.pointKey());
        assertEquals(3.0, result.metricValue());
        assertNull(result.data());
    }

    private IngestMessageValidator validator() {
        return new IngestMessageValidator(objectMapper, deviceRegistry);
    }
}
