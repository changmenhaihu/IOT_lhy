package org.lhy.iotplatform.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.audit.AuditLogDTO;
import org.lhy.iotplatform.convert.OperateLogConvert;
import org.lhy.iotplatform.dto.security.AuditLogQuery;
import org.lhy.iotplatform.dto.security.AuditLogResponse;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.entity.SysOperateLog;
import org.lhy.iotplatform.mapper.SysOperateLogMapper;
import org.lhy.iotplatform.service.AuditLogService;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class AuditLogServiceImpl implements AuditLogService {

    private static final long MAX_PAGE_SIZE = 100;

    private final SysOperateLogMapper sysOperateLogMapper;
    private final OperateLogConvert operateLogConvert;

    @Override
    public void save(AuditLogDTO dto) {
        SysOperateLog entity = operateLogConvert.toEntity(dto);
        sysOperateLogMapper.insert(entity);
    }

    @Override
    public PageResult<AuditLogResponse> page(AuditLogQuery query) {
        long page = Math.max(query.page(), 1);
        long size = Math.min(Math.max(query.size(), 1), MAX_PAGE_SIZE);
        String module = query.module() == null ? null : query.module().trim();
        LambdaQueryWrapper<SysOperateLog> wrapper = new LambdaQueryWrapper<SysOperateLog>()
                .eq(query.userId() != null, SysOperateLog::getUserId, query.userId())
                .eq(module != null && !module.isEmpty(), SysOperateLog::getModule, module)
                .eq(query.isSuccess() != null, SysOperateLog::getIsSuccess, query.isSuccess())
                .orderByDesc(SysOperateLog::getId);
        Page<SysOperateLog> result = sysOperateLogMapper.selectPage(new Page<>(page, size), wrapper);
        List<AuditLogResponse> records = result.getRecords().stream()
                .map(operateLogConvert::toResponse)
                .toList();
        return new PageResult<>(records, result.getTotal(), page, size);
    }
}
