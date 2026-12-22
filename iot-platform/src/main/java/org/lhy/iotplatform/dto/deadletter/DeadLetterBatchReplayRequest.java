package org.lhy.iotplatform.dto.deadletter;

import java.util.List;

/**
 * 批量重放请求。
 * <p>
 * 传 {@code ids} 时按指定 ID 重放；不传时按 {@code deviceId} / {@code errorType}
 * 过滤 PENDING 且仍有额度的死信，最多取 {@code limit} 条。
 *
 * @param limit 为 null 时用配置默认条数，超过硬上限按硬上限截断
 */
public record DeadLetterBatchReplayRequest(
        List<Long> ids,
        String deviceId,
        String errorType,
        Integer limit) {
}