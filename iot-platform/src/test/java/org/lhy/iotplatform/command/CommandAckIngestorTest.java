package org.lhy.iotplatform.command;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.config.CommandProperties;
import org.lhy.iotplatform.dto.command.CommandAckEvent;
import org.lhy.iotplatform.service.DeviceCommandService;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class CommandAckIngestorTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void dropsInvalidAcks() throws Exception {
        DeviceCommandService service = mock(DeviceCommandService.class);
        CommandAckIngestor ingestor = newIngestor(service, 10);
        ingestor.start();
        try {
            String valid = ackJson("cmd-1", "dev-1", "SUCCESS", null, null, false, 1, "col-1", 1L);
            ingestor.onAck(null, valid);
            ingestor.onAck("  ", valid);
            ingestor.onAck("dev-1", null);
            ingestor.onAck("dev-1", "{not-json");
            ingestor.onAck("dev-1", ackJson("cmd-1", "dev-2", "SUCCESS", null, null, false, 1, "col-1", 1L));
            ingestor.onAck("dev-1", ackJson("  ", "dev-1", "SUCCESS", null, null, false, 1, "col-1", 1L));
            ingestor.onAck("dev-1", ackJson("c".repeat(37), "dev-1", "SUCCESS", null, null, false, 1, "col-1", 1L));
            ingestor.onAck("dev-1", ackJson("cmd-1", "dev-1", "BROKEN", null, null, false, 1, "col-1", 1L));
            ingestor.onAck("dev-1", ackJson("cmd-1", "dev-1", "SUCCESS", null, null, false, 0, "col-1", 1L));
            ingestor.onAck("dev-1", ackJson("cmd-1", "dev-1", "SUCCESS", null, null, false, null, "col-1", 1L));
            ingestor.onAck("dev-1", ackJson("cmd-1", "dev-1", "SUCCESS", null, null, false, 1, "col-1", 0L));

            Thread.sleep(300L);
            verifyNoInteractions(service);
        } finally {
            ingestor.stop();
        }
    }

    @Test
    void normalizesAndForwardsAcks() throws Exception {
        DeviceCommandService service = mock(DeviceCommandService.class);
        List<CommandAckEvent> events = new CopyOnWriteArrayList<>();
        CountDownLatch latch = new CountDownLatch(2);
        doAnswer(invocation -> {
            events.add(invocation.getArgument(0));
            latch.countDown();
            return null;
        }).when(service).applyAck(any());

        CommandAckIngestor ingestor = newIngestor(service, 10);
        ingestor.start();
        try {
            long before = System.currentTimeMillis();
            ingestor.onAck("dev-1", ackJson(" cmd-1 ", " dev-1 ", " success ",
                    "SHOULD_DROP", "SHOULD_DROP", true, 2, " col-1 ", 123L));
            ingestor.onAck("dev-1", ackJson("cmd-2", "dev-1", "failed",
                    "  DEVICE_UNREACHABLE  ", "  " + "e".repeat(300) + "  ", true, 1, "col-1", 456L));

            assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();
            CommandAckEvent success = events.get(0);
            assertThat(success.commandId()).isEqualTo("cmd-1");
            assertThat(success.deviceId()).isEqualTo("dev-1");
            assertThat(success.status()).isEqualTo("SUCCESS");
            assertThat(success.errorCode()).isNull();
            assertThat(success.errorMessage()).isNull();
            assertThat(success.retryable()).isFalse();
            assertThat(success.attempt()).isEqualTo(2);
            assertThat(success.collectorId()).isEqualTo("col-1");
            assertThat(success.receivedAt()).isNotNull();
            long receivedEpoch = success.receivedAt()
                    .atZone(java.time.ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli();
            assertThat(receivedEpoch).isGreaterThanOrEqualTo(before - 1000L);

            CommandAckEvent failed = events.get(1);
            assertThat(failed.commandId()).isEqualTo("cmd-2");
            assertThat(failed.status()).isEqualTo("FAILED");
            assertThat(failed.errorCode()).isEqualTo("DEVICE_UNREACHABLE");
            assertThat(failed.errorMessage()).hasSize(255);
            assertThat(failed.retryable()).isTrue();
            assertThat(failed.attempt()).isEqualTo(1);
        } finally {
            ingestor.stop();
        }
    }

    @Test
    void recoversAfterQueueFullDrop() throws Exception {
        DeviceCommandService service = mock(DeviceCommandService.class);
        List<String> appliedIds = new CopyOnWriteArrayList<>();
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch twoApplied = new CountDownLatch(2);
        CountDownLatch thirdApplied = new CountDownLatch(1);
        doAnswer(invocation -> {
            CommandAckEvent event = invocation.getArgument(0);
            appliedIds.add(event.commandId());
            if (appliedIds.size() == 1) {
                firstEntered.countDown();
                releaseFirst.await(2, TimeUnit.SECONDS);
            }
            twoApplied.countDown();
            if (appliedIds.size() == 3) {
                thirdApplied.countDown();
            }
            return null;
        }).when(service).applyAck(any());

        CommandAckIngestor ingestor = newIngestor(service, 1);
        ingestor.start();
        try {
            ingestor.onAck("dev-1", ackJson("cmd-1", "dev-1", "SUCCESS", null, null, false, 1, "col-1", 1L));
            assertThat(firstEntered.await(2, TimeUnit.SECONDS)).isTrue();

            ingestor.onAck("dev-1", ackJson("cmd-2", "dev-1", "SUCCESS", null, null, false, 1, "col-1", 1L));
            ingestor.onAck("dev-1", ackJson("cmd-3", "dev-1", "SUCCESS", null, null, false, 1, "col-1", 1L));
            releaseFirst.countDown();
            assertThat(twoApplied.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(appliedIds).containsExactly("cmd-1", "cmd-2");

            ingestor.onAck("dev-1", ackJson("cmd-4", "dev-1", "SUCCESS", null, null, false, 1, "col-1", 1L));
            assertThat(thirdApplied.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(appliedIds).containsExactly("cmd-1", "cmd-2", "cmd-4");
        } finally {
            releaseFirst.countDown();
            ingestor.stop();
        }
    }

    private CommandAckIngestor newIngestor(DeviceCommandService service, int capacity) {
        CommandProperties properties = new CommandProperties();
        properties.setAckQueueCapacity(capacity);
        return new CommandAckIngestor(objectMapper, service, properties);
    }

    private String ackJson(String commandId, String deviceId, String status, String errorCode,
                           String errorMessage, Boolean retryable, Integer attempt,
                           String collectorId, Long timestamp) throws Exception {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("commandId", commandId);
        map.put("deviceId", deviceId);
        map.put("status", status);
        map.put("errorCode", errorCode);
        map.put("errorMessage", errorMessage);
        map.put("retryable", retryable);
        map.put("attempt", attempt);
        map.put("collectorId", collectorId);
        map.put("timestamp", timestamp);
        return objectMapper.writeValueAsString(map);
    }
}
