package org.lhy.iotplatform.ingest;

public enum IngestRejectionReason {
    INVALID_JSON,
    INVALID_DEVICE_ID,
    DEVICE_MISMATCH,
    UNKNOWN_DEVICE,
    DEVICE_DISABLED,
    UNKNOWN_POINT,
    POINT_DISABLED,
    REGISTRY_UNAVAILABLE,
    VALUE_MISSING,
    VALUE_NOT_FINITE
}
