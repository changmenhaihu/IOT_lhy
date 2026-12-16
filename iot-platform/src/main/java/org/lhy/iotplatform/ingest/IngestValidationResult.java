package org.lhy.iotplatform.ingest;

import org.lhy.iotplatform.entity.DeviceData;

public record IngestValidationResult(DeviceData data,
                                     IngestRejectionReason reason,
                                     String topicDeviceId,
                                     String deviceId,
                                     String pointKey,
                                     Double metricValue) {

    public boolean accepted() {
        return data != null;
    }

    public static IngestValidationResult accepted(DeviceData data, String topicDeviceId) {
        return new IngestValidationResult(data, null, topicDeviceId, data.getDeviceId(),
                data.getPointKey(), data.getMetricValue());
    }

    public static IngestValidationResult rejected(IngestRejectionReason reason,
                                                   String topicDeviceId,
                                                   String deviceId,
                                                   String pointKey,
                                                   Double metricValue) {
        return new IngestValidationResult(null, reason, topicDeviceId, deviceId, pointKey, metricValue);
    }
}
