package org.lhy.iotplatform.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "iot.mqtt")
public class MqttProperties {

    private String brokerUrl = "tcp://localhost:1883";
    private String subscriberClientId = "iot-platform-sub";
    private String publisherClientIdPrefix = "platform-publisher-";
    private String dataTopic = "device/sim-01/data";
    private String commandTopic = "device/sim-01/cmd";
    private int qos = 1;
}
