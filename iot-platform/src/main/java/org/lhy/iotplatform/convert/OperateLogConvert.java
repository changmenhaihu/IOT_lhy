package org.lhy.iotplatform.convert;

import org.lhy.iotplatform.audit.AuditLogDTO;
import org.lhy.iotplatform.dto.security.AuditLogResponse;
import org.lhy.iotplatform.entity.SysOperateLog;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.IGNORE)
public interface OperateLogConvert {

    SysOperateLog toEntity(AuditLogDTO dto);

    AuditLogResponse toResponse(SysOperateLog entity);
}
