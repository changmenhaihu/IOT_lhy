package org.lhy.iotplatform.ingest;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.StringJoiner;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.function.LongSupplier;

@Slf4j
@Component
public class IngestQualityMonitor {

    private static final long WARN_INTERVAL_MS = 60_000L;
    private static final int MAX_THROTTLE_KEYS = 10_000;

    private final LongSupplier clock;
    private final AtomicLong accepted = new AtomicLong();
    private final AtomicLongArray rejected =
            new AtomicLongArray(IngestRejectionReason.values().length);
    private final ConcurrentHashMap<String, ThrottleState> throttle = new ConcurrentHashMap<>();

    private long lastAccepted;
    private final long[] lastRejected = new long[IngestRejectionReason.values().length];

    @Autowired
    public IngestQualityMonitor() {
        this(System::currentTimeMillis);
    }

    IngestQualityMonitor(LongSupplier clock) {
        this.clock = clock;
    }

    public void recordAccepted() {
        accepted.incrementAndGet();
    }

    public void recordRejected(IngestValidationResult result) {
        IngestRejectionReason reason = result.reason();
        rejected.incrementAndGet(reason.ordinal());

        String key = throttleKey(result);
        if (!throttle.containsKey(key) && throttle.size() >= MAX_THROTTLE_KEYS) {
            throttle.clear();
        }
        ThrottleState state = throttle.computeIfAbsent(key, ignored -> new ThrottleState());

        long now = clock.getAsLong();
        boolean warn;
        long suppressed = 0;
        synchronized (state) {
            if (state.lastWarnAt == Long.MIN_VALUE || now - state.lastWarnAt >= WARN_INTERVAL_MS) {
                warn = true;
                suppressed = state.suppressed;
                state.suppressed = 0;
                state.lastWarnAt = now;
            } else {
                state.suppressed++;
                warn = false;
            }
        }

        if (warn) {
            log.warn("入库数据被拒绝 reason={} deviceId={} pointKey={} topicDeviceId={} value={} suppressed={}",
                    reason, result.deviceId(), result.pointKey(), result.topicDeviceId(),
                    result.metricValue(), suppressed);
        }
    }

    @Scheduled(fixedDelayString = "${iot.ingest.quality.summary-interval-ms:60000}")
    public synchronized void logSummary() {
        long acceptedTotal = accepted.get();
        long acceptedDelta = acceptedTotal - lastAccepted;
        lastAccepted = acceptedTotal;

        long rejectedDelta = 0;
        StringJoiner details = new StringJoiner(", ");
        for (IngestRejectionReason reason : IngestRejectionReason.values()) {
            long total = rejected.get(reason.ordinal());
            long delta = total - lastRejected[reason.ordinal()];
            lastRejected[reason.ordinal()] = total;
            if (delta > 0) {
                rejectedDelta += delta;
                details.add(reason.name() + "=" + delta);
            }
        }

        if (acceptedDelta == 0 && rejectedDelta == 0) {
            return;
        }
        log.info("入库质量汇总 accepted={} rejected={} details={}",
                acceptedDelta, rejectedDelta, rejectedDelta == 0 ? "none" : details.toString());
    }

    long acceptedTotal() {
        return accepted.get();
    }

    long rejectedTotal(IngestRejectionReason reason) {
        return rejected.get(reason.ordinal());
    }

    private String throttleKey(IngestValidationResult result) {
        String deviceId = result.deviceId();
        if (deviceId == null || deviceId.isBlank()) {
            deviceId = result.topicDeviceId();
        }
        return result.reason().name() + '|' + (deviceId == null ? "" : deviceId)
                + '|' + (result.pointKey() == null ? "" : result.pointKey());
    }

    private static final class ThrottleState {
        private long lastWarnAt = Long.MIN_VALUE;
        private long suppressed;
    }
}
