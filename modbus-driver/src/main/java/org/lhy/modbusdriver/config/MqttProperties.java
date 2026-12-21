package org.lhy.modbusdriver.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

@Data
@ConfigurationProperties(prefix = "iot.mqtt")
public class MqttProperties {

    private String brokerUrl = "tcp://localhost:1883";
    private String clientId = "modbus-driver-01";
    private int qos = 1;

    /** 首次连接最大尝试次数（含首次）；用于容忍 Broker 容器已监听端口但 MQTT 协议栈尚未就绪的启动竞态。 */
    private int connectAttempts = 5;
    /** 首次连接重试的基础退避时间（毫秒）。 */
    private long connectRetryBaseDelayMs = 500;
    /** 首次连接重试的最大退避时间（毫秒）。 */
    private long connectRetryMaxDelayMs = 5000;
}
