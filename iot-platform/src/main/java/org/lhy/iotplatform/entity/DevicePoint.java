package org.lhy.iotplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("device_point")
public class DevicePoint {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String deviceId;
    private String pointKey;
    private String pointName;
    private Integer registerAddress;
    private Integer registerCount;
    private String dataType;
    private String byteOrder;
    private BigDecimal scaleFactor;
    private BigDecimal valueOffset;
    private String unit;
    private Boolean writable;
    private Boolean enabled;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
