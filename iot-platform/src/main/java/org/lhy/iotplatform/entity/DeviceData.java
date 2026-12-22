package org.lhy.iotplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;
@Data
@TableName("device_data")
public class DeviceData {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String deviceId;
    private String pointKey;
    private Double metricValue;
    private LocalDateTime eventTime;
    private LocalDateTime receivedAt;


}