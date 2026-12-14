package org.lhy.iotplatform.convert;

import org.lhy.iotplatform.entity.DeviceData;
import org.lhy.iotplatform.dto.DeviceDataDto;


public final class DeviceDataConvert {

    private static final String DEFAULT_POINT_KEY = "value";

    private DeviceDataConvert() {}   // 工具类禁止实例化

    /** DTO → Entity，纯字段映射，不负责时间戳等业务字段 */
    public static DeviceData toEntity(DeviceDataDto dto) {
        DeviceData data = new DeviceData();
        data.setDeviceId(dto.getDeviceId());
        String pointKey = dto.getPointKey();
        data.setPointKey(pointKey == null || pointKey.isBlank()
                ? DEFAULT_POINT_KEY : pointKey.trim());
        data.setMetricValue(dto.getValue());
        return data;
    }
}