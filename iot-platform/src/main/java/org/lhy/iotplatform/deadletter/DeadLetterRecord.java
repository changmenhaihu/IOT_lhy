package org.lhy.iotplatform.deadletter;

import org.lhy.iotplatform.entity.DeviceData;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;

/**
 * 死信记录：描述一条"数据合法但持久化失败"的数据及其失败上下文。
 * <p>
 * 作为存储层与调用方之间的契约，屏蔽具体存储后端（JSONL / DB / 对象存储）差异，
 * 为后续死信重放与管理接口提供统一的数据模型。
 *
 * @param deviceId    设备 ID
 * @param pointKey    点位键
 * @param metricValue 采集值
 * @param eventTime   数据事件时间（可能为 null，兼容旧报文）
 * @param receivedAt  平台接收时间
 * @param failedAt    写入死信时刻
 * @param errorType   失败原因分类
 * @param error       失败详情
 * @param attempts    累计尝试次数
 */
public record DeadLetterRecord(
        String deviceId,
        String pointKey,
        Double metricValue,
        LocalDateTime eventTime,
        LocalDateTime receivedAt,
        OffsetDateTime failedAt,
        DeadLetterErrorType errorType,
        String error,
        int attempts) {

    /** 从入库实体构造死信记录，失败时刻取当前时间。 */
    public static DeadLetterRecord of(DeviceData data, int attempts,
                                      DeadLetterErrorType errorType, String error) {
        return new DeadLetterRecord(
                data.getDeviceId(),
                data.getPointKey(),
                data.getMetricValue(),
                data.getEventTime(),
                data.getReceivedAt(),
                OffsetDateTime.now(),
                errorType,
                error,
                attempts);
    }
}
