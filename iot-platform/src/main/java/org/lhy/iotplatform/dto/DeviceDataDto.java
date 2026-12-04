package org.lhy.iotplatform.dto;

import lombok.Data;

@Data
public class DeviceDataDto {
    // 和前端/MQTT 报文中的 key 一模一样：{"deviceId":"sim-01","value":888}
    private String deviceId;
    private double value;
}
