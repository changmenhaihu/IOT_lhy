package org.lhy.iotplatform.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.IngestProperties;
import org.lhy.iotplatform.convert.DeviceDataConvert;
import org.lhy.iotplatform.deadletter.DeadLetterWriter;
import org.lhy.iotplatform.dto.DeviceDataDto;
import org.lhy.iotplatform.entity.DeviceData;
import org.lhy.iotplatform.mapper.DeviceDataMapper;
import org.lhy.iotplatform.service.DeviceDataService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.sql.DataTruncation;
import java.sql.SQLDataException;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTimeoutException;
import java.sql.SQLTransientConnectionException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ThreadLocalRandom;

@Slf4j
@Service
@RequiredArgsConstructor
public class DeviceDataServiceImpl
        extends ServiceImpl<DeviceDataMapper, DeviceData>
        implements DeviceDataService {

    private static final int MAX_LIMIT = 500;
    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final ConcurrentLinkedQueue<BufferedData> buffer = new ConcurrentLinkedQueue<>();
    private final Object queueLock = new Object();
    private int bufferSize;

    private final ObjectMapper objectMapper;
    private final IngestProperties ingestProperties;
    private final DeadLetterWriter deadLetterWriter;
    private final TransactionTemplate transactionTemplate;

    private int consecutiveFailures;
    private volatile long nextAttemptAt;

    @Override
    public void onMessage(String json) {
        DeviceData data = parse(json);
        if (data != null) {
            enqueue(new BufferedData(data, 0));
        }
    }

    @Scheduled(fixedDelayString = "${iot.ingest.flush-interval-ms:500}")
    public void flush() {
        if (System.currentTimeMillis() < nextAttemptAt) {
            return;
        }

        List<BufferedData> batch = drainBatch(ingestProperties.getBatchSize());
        if (batch.isEmpty()) {
            return;
        }

        try {
            List<DeviceData> rows = batch.stream().map(BufferedData::data).toList();
            transactionTemplate.executeWithoutResult(
                    status -> saveBatch(rows, ingestProperties.getBatchSize()));
            if (consecutiveFailures > 0) {
                log.info("批量入库恢复，此前连续失败 {} 次", consecutiveFailures);
            }
            consecutiveFailures = 0;
            nextAttemptAt = 0;
        } catch (Exception e) {
            if (isConnectionFailure(e)) {
                handleConnectionFailure(batch, e, "批量");
            } else {
                handleDataFailure(batch, e);
            }
        }
    }

    @Override
    public List<DeviceData> getRecentData(String deviceId, String pointKey, Instant from, Instant to, int limit) {
        int capped = Math.min(Math.max(limit, 1), MAX_LIMIT);
        LambdaQueryWrapper<DeviceData> wrapper = new LambdaQueryWrapper<DeviceData>()
                .eq(DeviceData::getDeviceId, deviceId)
                .orderByDesc(DeviceData::getReceivedAt)
                .last("LIMIT " + capped);

        if (pointKey != null && !pointKey.isBlank()) {
            wrapper.eq(DeviceData::getPointKey, pointKey.trim());
        }
        if (from != null && to != null) {
            wrapper.between(DeviceData::getReceivedAt,
                    LocalDateTime.ofInstant(from, ZONE),
                    LocalDateTime.ofInstant(to, ZONE));
        }
        return list(wrapper);
    }

    private void handleConnectionFailure(List<BufferedData> batch, Exception e, String stage) {
        requeueAll(batch);
        int failures = ++consecutiveFailures;
        long backoff = calculateBackoff(failures);
        nextAttemptAt = System.currentTimeMillis() + backoff;
        log.warn("{}入库连接失败，{} 条回队，连续失败 {} 次，队列积压 {}，{} ms 后重试: {}",
                stage, batch.size(), failures, queueDepth(), backoff, rootMessage(e));
    }

    private void handleDataFailure(List<BufferedData> batch, Exception batchError) {
        int success = 0;
        int requeued = 0;
        int deadLettered = 0;

        for (int i = 0; i < batch.size(); i++) {
            BufferedData item = batch.get(i);
            try {
                save(item.data());
                success++;
            } catch (Exception e) {
                if (isConnectionFailure(e)) {
                    List<BufferedData> remaining = new ArrayList<>(batch.subList(i, batch.size()));
                    handleConnectionFailure(remaining, e, "逐条降级");
                    log.warn("逐条降级中断，已完成 {} 条", success);
                    return;
                }

                int attempts = item.attempts() + 1;
                if (attempts < ingestProperties.getRecordMaxAttempts()) {
                    enqueue(new BufferedData(item.data(), attempts));
                    requeued++;
                } else {
                    deadLetterWriter.write(item.data(), attempts, classifyErrorType(e), rootMessage(e));
                    deadLettered++;
                }
            }
        }

        log.error("批量入库失败，逐条降级完成 success={} requeued={} deadLettered={} 队列积压 {} batchError={}",
                success, requeued, deadLettered, queueDepth(), rootMessage(batchError));
    }

    private void enqueue(BufferedData item) {
        BufferedData evicted = null;
        synchronized (queueLock) {
            buffer.offer(item);
            bufferSize++;
            if (bufferSize > ingestProperties.getQueueCapacity()) {
                evicted = buffer.poll();
                if (evicted != null) {
                    bufferSize--;
                }
            }
        }
        if (evicted != null) {
            deadLetterWriter.write(evicted.data(), evicted.attempts(), "QUEUE_OVERFLOW",
                    "队列容量 " + ingestProperties.getQueueCapacity() + " 已满，淘汰最旧数据");
        }
    }

    private void requeueAll(List<BufferedData> items) {
        for (BufferedData item : items) {
            enqueue(item);
        }
    }

    private List<BufferedData> drainBatch(int maxSize) {
        List<BufferedData> batch = new ArrayList<>(maxSize);
        synchronized (queueLock) {
            BufferedData item;
            while (batch.size() < maxSize && (item = buffer.poll()) != null) {
                bufferSize--;
                batch.add(item);
            }
        }
        return batch;
    }

    private int queueDepth() {
        synchronized (queueLock) {
            return bufferSize;
        }
    }

    private long calculateBackoff(int failures) {
        long base = Math.max(1, ingestProperties.getRetryBaseBackoffMs());
        long max = Math.max(base, ingestProperties.getRetryMaxBackoffMs());
        long delay = base;
        for (int i = 1; i < failures && delay < max; i++) {
            delay = Math.min(delay * 2, max);
        }
        long jitterBound = Math.max(1, delay / 5);
        long jitter = ThreadLocalRandom.current().nextLong(-jitterBound, jitterBound + 1);
        return Math.max(1, Math.min(delay + jitter, max));
    }

    private boolean isConnectionFailure(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof SQLException sqlException) {
                String sqlState = sqlException.getSQLState();
                if (sqlState != null && sqlState.startsWith("08")) {
                    return true;
                }
            }
            if (current instanceof SQLTransientConnectionException
                    || current instanceof SQLNonTransientConnectionException
                    || current instanceof SQLTimeoutException
                    || current instanceof SocketTimeoutException
                    || current instanceof ConnectException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private String classifyErrorType(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            if (current instanceof DataTruncation
                    || current instanceof SQLDataException
                    || current instanceof SQLIntegrityConstraintViolationException) {
                return "DATA";
            }
            if (current instanceof SQLException sqlException) {
                String sqlState = sqlException.getSQLState();
                if (sqlState != null && (sqlState.startsWith("22") || sqlState.startsWith("23"))) {
                    return "DATA";
                }
            }
            current = current.getCause();
        }
        return "UNKNOWN";
    }

    private String rootMessage(Throwable throwable) {
        Throwable root = throwable;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }

    private DeviceData parse(String json) {
        try {
            DeviceDataDto dto = objectMapper.readValue(json, DeviceDataDto.class);
            DeviceData data = DeviceDataConvert.toEntity(dto);
            data.setReceivedAt(LocalDateTime.now(ZONE));
            return data;
        } catch (JacksonException e) {
            log.error("解析设备上报JSON失败，内容：{}", json, e);
            return null;
        }
    }

    private record BufferedData(DeviceData data, int attempts) {
    }
}
