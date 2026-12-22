package org.lhy.iotplatform.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "iot.command")
public class CommandProperties {

    private long ackTimeoutMs = 5000;
    private int maxAttempts = 3;
    private long scanIntervalMs = 1000;
    private int ackQueueCapacity = 1000;
    private OfflinePolicy offlinePolicy = OfflinePolicy.LENIENT;
}
