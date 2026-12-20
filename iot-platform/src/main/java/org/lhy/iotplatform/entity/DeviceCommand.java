package org.lhy.iotplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("device_command")
public class DeviceCommand {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String commandId;
    private String deviceId;
    private String pointKey;
    private BigDecimal commandValue;
    private String status;
    private Integer attempt;
    private Integer maxAttempts;
    private LocalDateTime nextRetryAt;
    private LocalDateTime expiresAt;
    private LocalDateTime lastSentAt;
    private LocalDateTime ackedAt;
    private LocalDateTime timeoutAt;
    private Boolean lateAck;
    private String errorCode;
    private String errorMessage;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
