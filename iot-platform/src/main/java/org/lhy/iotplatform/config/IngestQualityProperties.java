package org.lhy.iotplatform.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "iot.ingest.quality")
public class IngestQualityProperties {

    private long refreshIntervalMs = 30000;
    private long negativeCacheTtlMs = 5000;
    private long summaryIntervalMs = 60000;
}
