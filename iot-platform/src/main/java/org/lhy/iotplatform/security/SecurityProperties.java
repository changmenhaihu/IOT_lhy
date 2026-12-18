package org.lhy.iotplatform.security;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "iot.security")
public class SecurityProperties {

    private long tokenTtlSeconds = 7200;
    private long permCacheTtlSeconds = 1800;
}
