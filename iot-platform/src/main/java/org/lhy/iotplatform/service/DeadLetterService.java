package org.lhy.iotplatform.service;

import org.lhy.iotplatform.dto.deadletter.DeadLetterBatchReplayRequest;
import org.lhy.iotplatform.dto.deadletter.DeadLetterBatchReplayResponse;
import org.lhy.iotplatform.dto.deadletter.DeadLetterReplayResponse;
import org.lhy.iotplatform.dto.deadletter.DeadLetterResponse;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;

/**
 * 死信检索与人工重放。
 * <p>
 * 重放走独立通道直接幂等入库，不经内存缓冲队列，因此不会触发队列溢出死信；
 * 重放失败只原地累加 {@code replayCount} 与错误信息，绝不新增死信行，
 * 达到上限后转 ABANDONED 终态并拒绝后续重放，从根上避免死信循环入队。
 */
public interface DeadLetterService {

    /** 分页检索死信，可按设备、失败分类与状态过滤。 */
    PageResult<DeadLetterResponse> listDeadLetters(PageRequest pageRequest, String deviceId,
                                                  String errorType, String status);

    /** 查询单条死信详情。 */
    DeadLetterResponse getDeadLetter(long id);

    /** 人工重放单条死信。 */
    DeadLetterReplayResponse replay(long id);

    /** 人工批量重放：指定 ID 或按过滤条件取候选。 */
    DeadLetterBatchReplayResponse replayBatch(DeadLetterBatchReplayRequest request);

    /** 人工放弃：置 ABANDONED 终态，后续重放一律拒绝。 */
    DeadLetterResponse abandon(long id, String reason);
}