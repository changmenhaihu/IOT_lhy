package org.lhy.iotplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("collector_status")
public class CollectorStatus {

    @TableId(type = IdType.INPUT)
    private String collectorId;
    private String status;
    private String reason;
    private Long statusTime;
    private LocalDateTime updatedAt;
}
