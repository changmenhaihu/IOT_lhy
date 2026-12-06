package org.lhy.modbusdriver.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "iot.mqtt")
public class MqttProperties {

    private String brokerUrl = "tcp://localhost:1883";
    private String clientId = "modbus-driver-01";
    private String dataTopic = "device/sim-01/data";
    private String commandTopic = "device/sim-01/cmd";
    private String deviceId = "sim-01";
    private int qos = 1;
}
