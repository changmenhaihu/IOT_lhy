package org.lhy.iotplatform.dto.collector;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
//快照  结构是CollectorConfigResponse包含下面三个
public record CollectorConfigResponse(
        String version,
        Instant generatedAt,
        List<DeviceConfig> devices
) {

    public record DeviceConfig(
            String deviceId,
            String protocol,
            String host,
            int port,
            int slaveId,
            List<PointConfig> points,
            List<TaskConfig> tasks
    ) {
    }

    public record PointConfig(
            String pointKey,
            int registerAddress,
            int registerCount,
            String dataType,
            String byteOrder,
            BigDecimal scaleFactor,
            BigDecimal valueOffset,
            boolean writable
    ) {
    }

    public record TaskConfig(
            long taskId,
            String taskName,
            int startAddress,
            int registerCount,
            int pollIntervalMs
    ) {
    }
}
