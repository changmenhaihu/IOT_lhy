package org.lhy.iotplatform.service;

import org.lhy.iotplatform.audit.AuditLogDTO;
import org.lhy.iotplatform.dto.security.AuditLogQuery;
import org.lhy.iotplatform.dto.security.AuditLogResponse;
import org.lhy.iotplatform.dto.security.PageResult;

public interface AuditLogService {

    void save(AuditLogDTO dto);

    PageResult<AuditLogResponse> page(AuditLogQuery query);
}
