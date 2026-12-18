package org.lhy.iotplatform.audit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.lhy.iotplatform.annotation.OperateLog;
import org.lhy.iotplatform.security.AuthAttributes;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.LocalDateTime;
import java.util.UUID;

@Slf4j
@Aspect
@Component
@RequiredArgsConstructor
public class OperateLogAspect {

    private static final int MAX_PARAMS_LENGTH = 4000;
    private static final int MAX_RESULT_LENGTH = 4000;
    private static final int MAX_ERROR_LENGTH = 1000;

    private final AuditLogAsyncWriter auditLogAsyncWriter;
    private final ObjectMapper objectMapper;

    @Around("@annotation(org.lhy.iotplatform.annotation.OperateLog)")
    public Object around(ProceedingJoinPoint joinPoint) throws Throwable {
        long start = System.currentTimeMillis();
        AuditLogDTO dto = new AuditLogDTO();
        dto.setLogId(UUID.randomUUID().toString());
        dto.setIsSuccess(1);
        dto.setCreateTime(LocalDateTime.now());

        MethodSignature signature = (MethodSignature) joinPoint.getSignature();
        OperateLog operateLog = signature.getMethod().getAnnotation(OperateLog.class);
        if (operateLog != null) {
            dto.setModule(operateLog.module().getLabel());
            dto.setAction(operateLog.action());
        }
        fillRequestInfo(dto);
        dto.setRequestParams(truncate(safeSerialize(joinPoint.getArgs()), MAX_PARAMS_LENGTH));

        try {
            Object result = joinPoint.proceed();
            dto.setResponseResult(truncate(safeSerialize(result), MAX_RESULT_LENGTH));
            return result;
        } catch (Exception e) {
            dto.setIsSuccess(0);
            dto.setErrorMsg(truncate(e.getMessage(), MAX_ERROR_LENGTH));
            throw e;
        } finally {
            dto.setCostTime(System.currentTimeMillis() - start);
            try {
                auditLogAsyncWriter.write(dto);
            } catch (Exception e) {
                log.error("提交审计日志任务失败 logId={}", dto.getLogId(), e);
            }
        }
    }

    private void fillRequestInfo(AuditLogDTO dto) {
        HttpServletRequest request = currentRequest();
        if (request == null) {
            return;
        }
        dto.setRequestUrl(request.getRequestURI());
        dto.setRequestMethod(request.getMethod());
        dto.setIp(clientIp(request));
        if (request.getAttribute(AuthAttributes.USER_ID) instanceof Long userId) {
            dto.setUserId(userId);
        }
        if (request.getAttribute(AuthAttributes.USERNAME) instanceof String username) {
            dto.setUserName(username);
        }
    }

    private HttpServletRequest currentRequest() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            return servletAttributes.getRequest();
        }
        return null;
    }

    private String clientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            String first = forwardedFor.split(",")[0].trim();
            if (!first.isEmpty()) {
                return first;
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }

    private String safeSerialize(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException e) {
            return "序列化失败: " + e.getOriginalMessage();
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
