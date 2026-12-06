package org.lhy.modbusdriver.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "iot.modbus")
public class ModbusProperties {

    private String host = "127.0.0.1";
    private int port = 1502;
    private int slaveId = 1;
    private int startAddress = 0;
    private int registerCount = 10;
    private long pollIntervalMs = 5000;
}
