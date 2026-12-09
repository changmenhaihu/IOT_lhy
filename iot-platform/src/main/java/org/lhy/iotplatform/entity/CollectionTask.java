package org.lhy.iotplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("collection_task")
public class CollectionTask {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String taskName;
    private String deviceId;
    private Integer startAddress;
    private Integer registerCount;
    private Integer pollIntervalMs;
    private Boolean enabled;
    private String description;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
