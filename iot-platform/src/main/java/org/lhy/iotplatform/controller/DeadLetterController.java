package org.lhy.iotplatform.controller;

import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.annotation.OperateLog;
import org.lhy.iotplatform.annotation.RequirePerm;
import org.lhy.iotplatform.audit.AuditModule;
import org.lhy.iotplatform.dto.deadletter.DeadLetterBatchReplayRequest;
import org.lhy.iotplatform.dto.deadletter.DeadLetterBatchReplayResponse;
import org.lhy.iotplatform.dto.deadletter.DeadLetterReplayResponse;
import org.lhy.iotplatform.dto.deadletter.DeadLetterResponse;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.service.DeadLetterService;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * 死信管理接口。
 * <p>
 * 查看与处置权限分离：{@code deadletter:view} 只读，{@code deadletter:replay}
 * 才能重放或放弃，且处置操作全部记审计。
 */
@RestController
@RequestMapping("/api/dead-letters")
@RequiredArgsConstructor
public class DeadLetterController {

    private final DeadLetterService deadLetterService;

    @GetMapping
    @RequirePerm("deadletter:view")
    public PageResult<DeadLetterResponse> listDeadLetters(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size,
            @RequestParam(required = false) String deviceId,
            @RequestParam(required = false) String errorType,
            @RequestParam(required = false) String status) {
        return deadLetterService.listDeadLetters(PageRequest.of(page, size), deviceId, errorType, status);
    }

    @GetMapping("/{id}")
    @RequirePerm("deadletter:view")
    public DeadLetterResponse getDeadLetter(@PathVariable long id) {
        return deadLetterService.getDeadLetter(id);
    }

    @PostMapping("/{id}/replay")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RequirePerm("deadletter:replay")
    @OperateLog(module = AuditModule.DEAD_LETTER, action = "重放入库死信")
    public DeadLetterReplayResponse replay(@PathVariable long id) {
        return deadLetterService.replay(id);
    }

    @PostMapping("/replay")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @RequirePerm("deadletter:replay")
    @OperateLog(module = AuditModule.DEAD_LETTER, action = "批量重放入库死信")
    public DeadLetterBatchReplayResponse replayBatch(
            @RequestBody(required = false) DeadLetterBatchReplayRequest request) {
        return deadLetterService.replayBatch(request);
    }

    @PostMapping("/{id}/abandon")
    @RequirePerm("deadletter:replay")
    @OperateLog(module = AuditModule.DEAD_LETTER, action = "放弃入库死信")
    public DeadLetterResponse abandon(@PathVariable long id,
                                      @RequestParam(required = false) String reason) {
        return deadLetterService.abandon(id, reason);
    }
}