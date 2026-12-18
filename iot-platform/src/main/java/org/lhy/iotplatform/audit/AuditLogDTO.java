package org.lhy.iotplatform.audit;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AuditLogDTO {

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
