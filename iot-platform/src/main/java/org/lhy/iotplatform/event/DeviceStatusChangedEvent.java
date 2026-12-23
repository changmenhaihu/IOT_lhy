package org.lhy.iotplatform.event;

import org.lhy.iotplatform.dto.dashboard.DeviceStatusPayload;

/**
 * 设备 online 状态真正翻转（心跳上线、采集器离线、禁用、心跳超时），与状态历史同源。
 */
public record DeviceStatusChangedEvent(DeviceStatusPayload payload) {
}