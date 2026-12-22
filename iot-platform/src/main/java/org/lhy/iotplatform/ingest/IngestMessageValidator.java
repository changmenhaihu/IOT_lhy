package org.lhy.iotplatform.ingest;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.convert.DeviceDataConvert;
import org.lhy.iotplatform.dto.DeviceDataDto;
import org.lhy.iotplatform.entity.DeviceData;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.Optional;

@Slf4j
@Component
@RequiredArgsConstructor
public class IngestMessageValidator {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final ObjectMapper objectMapper;
    private final IngestDeviceRegistry deviceRegistry;

    public IngestValidationResult validate(String topicDeviceId, String json) {
        if (json == null || json.isBlank()) {
            return IngestValidationResult.rejected(
                    IngestRejectionReason.INVALID_JSON, topicDeviceId, null, null, null);
        }

        DeviceDataDto dto;
        try {
            dto = objectMapper.readValue(json, DeviceDataDto.class);
        } catch (JacksonException e) {
            log.debug("解析设备上报JSON失败 topicDeviceId={}: {}", topicDeviceId, e.getOriginalMessage());
            return IngestValidationResult.rejected(
                    IngestRejectionReason.INVALID_JSON, topicDeviceId, null, null, null);
        }
        if (dto == null) {
            return IngestValidationResult.rejected(
                    IngestRejectionReason.INVALID_JSON, topicDeviceId, null, null, null);
        }

        DeviceData data = DeviceDataConvert.toEntity(dto);
        String deviceId = data.getDeviceId() == null ? null : data.getDeviceId().trim();
        String pointKey = data.getPointKey();
        Double metricValue = data.getMetricValue();

        if (deviceId == null || deviceId.isEmpty()) {
            return IngestValidationResult.rejected(IngestRejectionReason.INVALID_DEVICE_ID,
                    topicDeviceId, deviceId, pointKey, metricValue);
        }
        if (topicDeviceId == null || !deviceId.equals(topicDeviceId)) {
            return IngestValidationResult.rejected(IngestRejectionReason.DEVICE_MISMATCH,
                    topicDeviceId, deviceId, pointKey, metricValue);
        }
        if (metricValue == null) {
            return IngestValidationResult.rejected(IngestRejectionReason.VALUE_MISSING,
                    topicDeviceId, deviceId, pointKey, null);
        }
        if (!Double.isFinite(metricValue)) {
            return IngestValidationResult.rejected(IngestRejectionReason.VALUE_NOT_FINITE,
                    topicDeviceId, deviceId, pointKey, metricValue);
        }

        Optional<IngestRejectionReason> rejection = deviceRegistry.check(deviceId, pointKey);
        if (rejection.isPresent()) {
            return IngestValidationResult.rejected(rejection.get(),
                    topicDeviceId, deviceId, pointKey, metricValue);
        }

        data.setDeviceId(deviceId);
        LocalDateTime now = LocalDateTime.now(ZONE);
        data.setEventTime(parseEventTime(dto.getEventTime(), now));
        data.setReceivedAt(now);
        return IngestValidationResult.accepted(data, topicDeviceId);
    }

    /** 解析驱动上报的事件时间；缺失或非法时回退到接收时间，保证 NOT NULL 且不拒收旧报文 */
    private LocalDateTime parseEventTime(String raw, LocalDateTime fallback) {
        if (raw == null || raw.isBlank()) {
            return fallback;
        }
        try {
            return LocalDateTime.ofInstant(Instant.parse(raw.trim()), ZONE);
        } catch (DateTimeParseException e) {
            log.debug("上报 eventTime 格式非法，回退到接收时间: {}", raw);
            return fallback;
        }
    }
}
