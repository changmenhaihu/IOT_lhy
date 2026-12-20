package org.lhy.iotplatform.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "iot.mqtt")
public class MqttProperties {

    private String brokerUrl = "tcp://localhost:1883";
    private String subscriberClientId = "iot-platform-sub";
    private String publisherClientIdPrefix = "platform-publisher-";
    private String dataTopic = "device/+/data";
    private String heartbeatTopic = "device/+/heartbeat";
    private String collectorStatusTopic = "collector/+/status";
    private String commandAckTopic = "device/+/cmd/ack";
    private int qos = 1;
}
