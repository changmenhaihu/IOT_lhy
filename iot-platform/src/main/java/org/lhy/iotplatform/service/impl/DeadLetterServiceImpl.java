package org.lhy.iotplatform.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.DeadLetterProperties;
import org.lhy.iotplatform.deadletter.DeadLetterErrorType;
import org.lhy.iotplatform.dto.deadletter.DeadLetterBatchReplayRequest;
import org.lhy.iotplatform.dto.deadletter.DeadLetterBatchReplayResponse;
import org.lhy.iotplatform.dto.deadletter.DeadLetterReplayResponse;
import org.lhy.iotplatform.dto.deadletter.DeadLetterResponse;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.entity.DeviceData;
import org.lhy.iotplatform.entity.DeviceDataDeadLetter;
import org.lhy.iotplatform.exception.ApiException;
import org.lhy.iotplatform.ingest.IngestErrorClassifier;
import org.lhy.iotplatform.mapper.DeviceDataDeadLetterMapper;
import org.lhy.iotplatform.mapper.DeviceDataMapper;
import org.lhy.iotplatform.service.DeadLetterService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeadLetterServiceImpl implements DeadLetterService {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final String STATUS_PENDING = "PENDING";
    private static final String STATUS_RESOLVED = "RESOLVED";
    private static final String STATUS_ABANDONED = "ABANDONED";
    private static final int MAX_ERROR_LENGTH = 1024;
    private static final int MAX_REASON_LENGTH = 1024;

    private final DeviceDataDeadLetterMapper deadLetterMapper;
    private final DeviceDataMapper deviceDataMapper;
    private final DeadLetterProperties properties;
    private final TransactionTemplate transactionTemplate;

    @Override
    public PageResult<DeadLetterResponse> listDeadLetters(PageRequest pageRequest, String deviceId,
                                                         String errorType, String status) {
        PageRequest page = pageRequest == null
                ? PageRequest.of(PageRequest.DEFAULT_PAGE, PageRequest.DEFAULT_SIZE) : pageRequest;
        String normalizedDeviceId = blankToNull(deviceId);
        String normalizedErrorType = normalizeErrorType(errorType);
        String normalizedStatus = normalizeStatus(status);

        LambdaQueryWrapper<DeviceDataDeadLetter> query = new LambdaQueryWrapper<DeviceDataDeadLetter>()
                .eq(normalizedDeviceId != null, DeviceDataDeadLetter::getDeviceId, normalizedDeviceId)
                .eq(normalizedErrorType != null, DeviceDataDeadLetter::getErrorType, normalizedErrorType)
                .eq(normalizedStatus != null, DeviceDataDeadLetter::getStatus, normalizedStatus)
                .orderByDesc(DeviceDataDeadLetter::getCreatedAt)
                .orderByDesc(DeviceDataDeadLetter::getId);
        Page<DeviceDataDeadLetter> result = deadLetterMapper.selectPage(
                new Page<>(page.page(), page.size()), query);
        List<DeadLetterResponse> records = result.getRecords().stream().map(this::toResponse).toList();
        return new PageResult<>(records, result.getTotal(), result.getCurrent(), result.getSize());
    }

    @Override
    public DeadLetterResponse getDeadLetter(long id) {
        return toResponse(require(id));
    }

    @Override
    public DeadLetterReplayResponse replay(long id) {
        DeviceDataDeadLetter row = require(id);
        int maxReplayAttempts = maxReplayAttempts();
        if (!STATUS_PENDING.equals(row.getStatus())) {
            throw ApiException.conflict("仅 PENDING 状态的死信可重放，当前状态: " + row.getStatus());
        }
        int currentCount = row.getReplayCount() == null ? 0 : row.getReplayCount();
        if (currentCount >= maxReplayAttempts) {
            // 额度已耗尽但状态仍为 PENDING（例如上限被调小），就地熔断，不再尝试入库
            deadLetterMapper.abandon(id, "重放次数已达上限 " + maxReplayAttempts, nowMillis());
            throw ApiException.conflict("重放次数已达上限 " + maxReplayAttempts + "，已熔断为 ABANDONED");
        }

        // 原子抢占额度：并发重放时只有一个请求能把 replay_count 加一
        int claimed = deadLetterMapper.claimForReplay(id, maxReplayAttempts, nowMillis());
        if (claimed == 0) {
            throw ApiException.conflict("死信状态已变化或重放额度已耗尽: " + id);
        }
        int newCount = currentCount + 1;

        try {
            // 独立通道直接幂等入库：不进内存队列，因此不会触发 QUEUE_OVERFLOW 死信
            DeviceData data = toDeviceData(row);
            transactionTemplate.executeWithoutResult(status -> deviceDataMapper.insertIgnoreOne(data));
        } catch (Exception e) {
            return handleReplayFailure(row, newCount, maxReplayAttempts, e);
        }

        LocalDateTime now = nowMillis();
        try {
            deadLetterMapper.markResolved(id, now);
        } catch (Exception e) {
            // 数据已入库，标记失败不影响正确性：下次重放会凭唯一键幂等安全收敛
            log.warn("死信已入库但标记 RESOLVED 失败 id={}: {}", id, e.toString());
        }
        log.info("死信重放成功 id={} device={} point={} replayCount={}",
                id, row.getDeviceId(), row.getPointKey(), newCount);
        return new DeadLetterReplayResponse(id, row.getDeviceId(), row.getPointKey(),
                STATUS_RESOLVED, true, newCount, null);
    }

    @Override
    public DeadLetterBatchReplayResponse replayBatch(DeadLetterBatchReplayRequest request) {
        int hardLimit = Math.max(1, properties.getMaxReplayBatchLimit());
        List<Long> candidates = resolveCandidates(request, hardLimit);

        List<DeadLetterReplayResponse> results = new ArrayList<>(candidates.size());
        int skipped = 0;
        for (Long id : candidates) {
            try {
                results.add(replay(id));
            } catch (ApiException e) {
                skipped++;
                log.info("批量重放跳过 id={}: {}", id, e.getMessage());
            }
        }
        int succeeded = (int) results.stream().filter(DeadLetterReplayResponse::success).count();
        int abandoned = (int) results.stream()
                .filter(r -> STATUS_ABANDONED.equals(r.status())).count();
        int failed = results.size() - succeeded - abandoned;
        log.info("批量死信重放完成 requested={} succeeded={} failed={} abandoned={} skipped={}",
                candidates.size(), succeeded, failed, abandoned, skipped);
        return new DeadLetterBatchReplayResponse(candidates.size(), succeeded, failed, abandoned,
                skipped, results);
    }

    @Override
    public DeadLetterResponse abandon(long id, String reason) {
        DeviceDataDeadLetter row = require(id);
        if (!STATUS_PENDING.equals(row.getStatus())) {
            throw ApiException.conflict("仅 PENDING 状态的死信可放弃，当前状态: " + row.getStatus());
        }
        String effectiveReason = blankToNull(reason) == null ? "人工放弃" : truncate(reason.trim(), MAX_REASON_LENGTH);
        int updated = deadLetterMapper.abandon(id, effectiveReason, nowMillis());
        if (updated == 0) {
            throw ApiException.conflict("死信状态已变化，放弃失败: " + id);
        }
        log.info("死信已人工放弃 id={} device={} reason={}", id, row.getDeviceId(), effectiveReason);
        return getDeadLetter(id);
    }

    /**
     * 重放失败处理：只更新当前行，不写新死信、不回内存队列。
     * 额度耗尽则转 ABANDONED 终态，此后重放请求一律 409。
     */
    private DeadLetterReplayResponse handleReplayFailure(DeviceDataDeadLetter row, int newCount,
                                                         int maxReplayAttempts, Exception e) {
        long id = row.getId();
        boolean exhausted = newCount >= maxReplayAttempts;
        String nextStatus = exhausted ? STATUS_ABANDONED : STATUS_PENDING;
        String errorType = IngestErrorClassifier.classify(e).name();
        String error = truncate(IngestErrorClassifier.rootMessage(e), MAX_ERROR_LENGTH);
        try {
            deadLetterMapper.markReplayFailed(id, errorType, error, nextStatus, nowMillis());
        } catch (Exception updateError) {
            log.warn("更新死信重放失败状态失败 id={}: {}", id, updateError.toString());
        }
        log.error("死信重放失败，不新增死信行 id={} device={} replayCount={}/{} exhausted={}: {}",
                id, row.getDeviceId(), newCount, maxReplayAttempts, exhausted, error);
        return new DeadLetterReplayResponse(id, row.getDeviceId(), row.getPointKey(),
                nextStatus, false, newCount, error);
    }

    private List<Long> resolveCandidates(DeadLetterBatchReplayRequest request, int hardLimit) {
        if (request != null && request.ids() != null && !request.ids().isEmpty()) {
            return request.ids().stream()
                    .filter(Objects::nonNull)
                    .distinct()
                    .limit(hardLimit)
                    .toList();
        }
        int defaultLimit = Math.min(Math.max(1, properties.getReplayBatchLimit()), hardLimit);
        int limit = request == null || request.limit() == null
                ? defaultLimit : Math.min(Math.max(1, request.limit()), hardLimit);
        String deviceId = request == null ? null : blankToNull(request.deviceId());
        String errorType = request == null ? null : normalizeErrorType(request.errorType());
        return deadLetterMapper.selectReplayableIds(deviceId, errorType, maxReplayAttempts(), limit);
    }

    private DeviceDataDeadLetter require(long id) {
        DeviceDataDeadLetter row = deadLetterMapper.selectById(id);
        if (row == null) {
            throw ApiException.notFound("死信不存在: " + id);
        }
        return row;
    }

    private DeviceData toDeviceData(DeviceDataDeadLetter row) {
        DeviceData data = new DeviceData();
        data.setDeviceId(row.getDeviceId());
        data.setPointKey(row.getPointKey());
        data.setMetricValue(row.getMetricValue());
        data.setEventTime(row.getEventTime());
        data.setReceivedAt(row.getReceivedAt() == null ? nowMillis() : row.getReceivedAt());
        return data;
    }

    private DeadLetterResponse toResponse(DeviceDataDeadLetter row) {
        int replayCount = row.getReplayCount() == null ? 0 : row.getReplayCount();
        boolean replayable = STATUS_PENDING.equals(row.getStatus()) && replayCount < maxReplayAttempts();
        return new DeadLetterResponse(
                row.getId(),
                row.getDeviceId(),
                row.getPointKey(),
                row.getMetricValue(),
                row.getEventTime(),
                row.getReceivedAt(),
                row.getErrorType(),
                row.getError(),
                row.getAttempts() == null ? 0 : row.getAttempts(),
                row.getStatus(),
                replayCount,
                replayable,
                row.getLastError(),
                row.getLastReplayedAt(),
                row.getResolvedAt(),
                row.getCreatedAt(),
                row.getUpdatedAt());
    }

    private int maxReplayAttempts() {
        return Math.max(1, properties.getMaxReplayAttempts());
    }

    private String normalizeStatus(String status) {
        String normalized = blankToNull(status);
        if (normalized == null) {
            return null;
        }
        String upper = normalized.toUpperCase(Locale.ROOT);
        if (!STATUS_PENDING.equals(upper) && !STATUS_RESOLVED.equals(upper) && !STATUS_ABANDONED.equals(upper)) {
            throw ApiException.badRequest("非法死信状态: " + status + "，可选 PENDING/RESOLVED/ABANDONED");
        }
        return upper;
    }

    private String normalizeErrorType(String errorType) {
        String normalized = blankToNull(errorType);
        if (normalized == null) {
            return null;
        }
        String upper = normalized.toUpperCase(Locale.ROOT);
        try {
            return DeadLetterErrorType.valueOf(upper).name();
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("非法死信失败分类: " + errorType);
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private String truncate(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        return value.length() > maxLength ? value.substring(0, maxLength) : value;
    }

    private LocalDateTime nowMillis() {
        return LocalDateTime.now(ZONE).truncatedTo(ChronoUnit.MILLIS);
    }
}