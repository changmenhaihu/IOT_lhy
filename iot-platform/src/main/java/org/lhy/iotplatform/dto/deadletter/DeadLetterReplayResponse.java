package org.lhy.iotplatform.dto.deadletter;

/**
 * 单条重放结果。
 * <p>
 * 重放失败不抛异常也不新增死信，而是以 {@code success=false} 返回，
 * 并给出重放后的最新状态：仍有额度为 PENDING，额度耗尽为 ABANDONED。
 *
 * @param status      重放后的死信状态
 * @param replayCount 本次重放后的累计重放次数
 * @param error       失败详情，成功时为 null
 */
public record DeadLetterReplayResponse(
        Long id,
        String deviceId,
        String pointKey,
        String status,
        boolean success,
        int replayCount,
        String error) {
}