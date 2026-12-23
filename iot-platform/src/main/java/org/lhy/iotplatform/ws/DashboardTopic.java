package org.lhy.iotplatform.ws;

import java.util.Locale;

/**
 * 看板可订阅的消息主题，每个主题绑定既有权限，无需新增权限种子。
 * <p>会话只能收到自身权限允许的主题，握手时至少需具备其中一项权限。</p>
 */
public enum DashboardTopic {

    DATA("data", "data:view"),
    DEVICE_STATUS("device_status", "device:view"),
    COMMAND_STATUS("command_status", "command:query");

    private final String code;
    private final String requiredPerm;

    DashboardTopic(String code, String requiredPerm) {
        this.code = code;
        this.requiredPerm = requiredPerm;
    }

    public String code() {
        return code;
    }

    public String requiredPerm() {
        return requiredPerm;
    }

    /**
     * 解析主题编码，未知返回 null 由调用方决定拒绝或忽略。
     */
    public static DashboardTopic fromCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        for (DashboardTopic topic : values()) {
            if (topic.code.equals(normalized)) {
                return topic;
            }
        }
        return null;
    }
}