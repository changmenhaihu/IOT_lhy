package org.lhy.modbusdriver.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "iot.collector")
public class CollectorProperties {

    private String id = "collector-01";
    private String configUrl = "http://localhost:8080/api/collector/config";
    private long refreshIntervalMs = 30000;
    private long heartbeatIntervalMs = 10000;
    private int requestTimeoutMs = 3000;
    private long deviceLockWaitMs = 1000;
    private int schedulerPoolSize = 4;
    private long shutdownJoinTimeoutMs = 6000;
    private long reconnectBaseBackoffMs = 1000;
    private long reconnectMaxBackoffMs = 30000;
    private long commandDedupTtlMs = 120000;
}
