package org.lhy.iotplatform.audit;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.service.AuditLogService;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class AuditLogAsyncWriter {

    private final AuditLogService auditLogService;

    @Async("auditLogExecutor")
    public void write(AuditLogDTO dto) {
        try {
            auditLogService.save(dto);
        } catch (DuplicateKeyException e) {
            log.warn("审计日志已存在，跳过重复写入 logId={}", dto.getLogId());
        } catch (Exception e) {
            log.error("异步保存审计日志失败 logId={}", dto.getLogId(), e);
        }
    }
}
