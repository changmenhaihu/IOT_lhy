package org.lhy.iotplatform.ingest;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.convert.DeviceDataConvert;
import org.lhy.iotplatform.dto.DeviceDataDto;
import org.lhy.iotplatform.entity.DeviceData;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.ZoneId;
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
        data.setReceivedAt(LocalDateTime.now(ZONE));
        return IngestValidationResult.accepted(data, topicDeviceId);
    }
}
