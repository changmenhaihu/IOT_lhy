package org.lhy.iotplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 设备数据入库死信。
 * <p>
 * 唯一键 {@code (device_id, point_key, event_time)} 与 {@code device_data} 的幂等键一致，
 * 保证同一条数据无论失败多少次都只占一行；{@code status} 进入 RESOLVED / ABANDONED
 * 后为终态，入库侧重复失败不会将其复活，从而避免死信循环入队。
 */
@Data
@TableName("device_data_dead_letter")
public class DeviceDataDeadLetter {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String deviceId;
    private String pointKey;
    private Double metricValue;
    private LocalDateTime eventTime;
    private LocalDateTime receivedAt;
    private String errorType;
    private String error;
    private Integer attempts;
    private String status;
    private Integer replayCount;
    private String lastError;
    private LocalDateTime lastReplayedAt;
    private LocalDateTime resolvedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}