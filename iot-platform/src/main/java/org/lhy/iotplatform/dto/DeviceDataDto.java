package org.lhy.iotplatform.dto;

import lombok.Data;

@Data
public class DeviceDataDto {
    // 和前端/MQTT 报文中的 key 一模一样：{"deviceId":"sim-01","pointKey":"value","value":888}
    private String deviceId;
    private String pointKey;
    // 用包装类型区分「缺失/null」与「真实的 0」；原始 double 会把缺失静默变成 0.0
    private Double value;
    // 采集事件时间（ISO-8601 UTC 字符串），由驱动采集时打点，重投时保持不变用于幂等去重
    private String eventTime;
}
