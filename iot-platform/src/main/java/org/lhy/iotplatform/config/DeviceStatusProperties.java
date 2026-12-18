package org.lhy.iotplatform.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "iot.device-status")
public class DeviceStatusProperties {

    private long heartbeatTimeoutMs = 30000;
    private long checkIntervalMs = 5000;
    private int queueCapacity = 10000;
    private int batchSize = 200;
}
