package org.lhy.iotplatform.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "iot.ingest")
public class IngestProperties {

    private int batchSize = 100;
    private long flushIntervalMs = 500;
    private long retryBaseBackoffMs = 1000;
    private long retryMaxBackoffMs = 30000;
    private int recordMaxAttempts = 3;
    private int queueCapacity = 10000;
    private String deadLetterDir = "data/dead-letter";
}
