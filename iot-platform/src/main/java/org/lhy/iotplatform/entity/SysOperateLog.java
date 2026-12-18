package org.lhy.iotplatform.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("sys_operate_log")
public class SysOperateLog {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String logId;
    private Long userId;
    private String userName;
    private String module;
    private String action;
    private String requestUrl;
    private String requestMethod;
    private String ip;
    private String requestParams;
    private String responseResult;
    private Integer isSuccess;
    private String errorMsg;
    private Long costTime;
    private LocalDateTime createTime;
}
