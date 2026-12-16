package org.lhy.iotplatform.service;

import com.baomidou.mybatisplus.extension.service.IService;
import org.lhy.iotplatform.entity.DeviceData;


import java.time.Instant;
import java.util.List;

public interface DeviceDataService extends IService<DeviceData> {

    /** MQTT 回调入口：校验通过后只入内存队列，不直接落库 */
    void onMessage(String topicDeviceId, String json);

    /** 查询某设备最近的历史数据（pointKey/from/to 可为空） */
    List<DeviceData> getRecentData(String deviceId, String pointKey, Instant from, Instant to, int limit);
}