package org.lhy.iotplatform.audit;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum AuditModule {

    DEVICE("设备管理"),
    POINT("点位管理"),
    TASK("采集任务"),
    CONTROL("远程控制"),
    DEAD_LETTER("入库死信"),
    USER("用户管理"),
    ROLE("角色管理"),
    PERMISSION("权限管理");

    private final String label;
}
