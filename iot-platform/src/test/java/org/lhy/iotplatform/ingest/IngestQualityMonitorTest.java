package org.lhy.iotplatform.ingest;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IngestQualityMonitorTest {

    private final AtomicLong now = new AtomicLong(1_000L);
    private Logger logger;
    private ListAppender<ILoggingEvent> appender;
    private IngestQualityMonitor monitor;

    @BeforeEach
    void setUp() {
        logger = (Logger) LoggerFactory.getLogger(IngestQualityMonitor.class);
        appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        monitor = new IngestQualityMonitor(now::get);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(appender);
    }

    @Test
    void countsAcceptedAndRejectedByReason() {
        monitor.recordAccepted();
        monitor.recordAccepted();
        monitor.recordRejected(rejected(IngestRejectionReason.UNKNOWN_POINT, "sim-01", "nope"));
        monitor.recordRejected(rejected(IngestRejectionReason.DEVICE_DISABLED, "sim-02", "value"));

        assertEquals(2, monitor.acceptedTotal());
        assertEquals(1, monitor.rejectedTotal(IngestRejectionReason.UNKNOWN_POINT));
        assertEquals(1, monitor.rejectedTotal(IngestRejectionReason.DEVICE_DISABLED));
        assertEquals(0, monitor.rejectedTotal(IngestRejectionReason.UNKNOWN_DEVICE));
    }

    @Test
    void throttlesWarnLogsForSameKeyAndReportsSuppressedCount() {
        IngestValidationResult result = rejected(IngestRejectionReason.UNKNOWN_POINT, "sim-01", "nope");

        monitor.recordRejected(result);
        monitor.recordRejected(result);
        monitor.recordRejected(result);
        assertEquals(1, events(Level.WARN).size());
        assertEquals(3, monitor.rejectedTotal(IngestRejectionReason.UNKNOWN_POINT));

        now.set(1_000L + 60_001L);
        monitor.recordRejected(result);

        List<ILoggingEvent> warns = events(Level.WARN);
        assertEquals(2, warns.size());
        assertTrue(warns.get(1).getFormattedMessage().contains("suppressed=2"));
    }

    @Test
    void logsDifferentKeysImmediately() {
        monitor.recordRejected(rejected(IngestRejectionReason.UNKNOWN_POINT, "sim-01", "nope"));
        monitor.recordRejected(rejected(IngestRejectionReason.UNKNOWN_POINT, "sim-01", "other"));

        assertEquals(2, events(Level.WARN).size());
    }

    @Test
    void summaryLogsIntervalDeltasAndSkipsIdleIntervals() {
        monitor.logSummary();
        assertEquals(0, events(Level.INFO).size());

        monitor.recordAccepted();
        monitor.recordRejected(rejected(IngestRejectionReason.UNKNOWN_POINT, "sim-01", "nope"));
        monitor.recordRejected(rejected(IngestRejectionReason.UNKNOWN_POINT, "sim-01", "nope"));
        monitor.logSummary();

        List<ILoggingEvent> infos = events(Level.INFO);
        assertEquals(1, infos.size());
        String first = infos.get(0).getFormattedMessage();
        assertTrue(first.contains("accepted=1"));
        assertTrue(first.contains("rejected=2"));
        assertTrue(first.contains("UNKNOWN_POINT=2"));

        monitor.logSummary();
        assertEquals(1, events(Level.INFO).size());

        monitor.recordRejected(rejected(IngestRejectionReason.DEVICE_DISABLED, "sim-02", "value"));
        monitor.logSummary();
        infos = events(Level.INFO);
        assertEquals(2, infos.size());
        String second = infos.get(1).getFormattedMessage();
        assertTrue(second.contains("accepted=0"));
        assertTrue(second.contains("rejected=1"));
        assertTrue(second.contains("DEVICE_DISABLED=1"));
    }

    private List<ILoggingEvent> events(Level level) {
        return appender.list.stream()
                .filter(event -> event.getLevel() == level)
                .toList();
    }

    private static IngestValidationResult rejected(IngestRejectionReason reason,
                                                   String deviceId, String pointKey) {
        return IngestValidationResult.rejected(reason, deviceId, deviceId, pointKey, 1.0);
    }
}
