package org.lhy.iotplatform.dto.deadletter;

import java.util.List;

/**
 * 批量重放汇总。
 *
 * @param requested 实际参与重放的条数
 * @param succeeded 成功入库条数
 * @param failed    失败但仍有重放额度的条数
 * @param abandoned 本次因额度耗尽而熔断的条数
 * @param skipped   因不存在、已终态或额度耗尽而跳过的条数
 */
public record DeadLetterBatchReplayResponse(
        int requested,
        int succeeded,
        int failed,
        int abandoned,
        int skipped,
        List<DeadLetterReplayResponse> results) {
}