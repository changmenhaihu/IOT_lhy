package org.lhy.iotplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("device_status_history")
public class DeviceStatusHistory {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String deviceId;
    private Boolean online;
    private Boolean reachable;
    private String offlineReason;
    private String collectorId;
    private LocalDateTime changedAt;
    private LocalDateTime createdAt;
}
