package org.lhy.iotplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("device")
public class Device {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String deviceId;
    private String deviceName;
    private String protocol;
    private String host;
    private Integer port;
    private Integer slaveId;
    private Boolean enabled;
    private Boolean online;
    private Boolean reachable;
    private LocalDateTime lastHeartbeatAt;
    private LocalDateTime lastCollectSuccessAt;
    private LocalDateTime offlineAt;
    private String offlineReason;
    private String collectorId;
    private String description;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
