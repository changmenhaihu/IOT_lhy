package org.lhy.iotplatform.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.config.DeviceStatusProperties;
import org.lhy.iotplatform.dto.status.CollectorStatusEvent;
import org.lhy.iotplatform.dto.status.HeartbeatUpdate;
import org.lhy.iotplatform.service.DeviceStatusService;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class DeviceStatusIngestorTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void dropsInvalidMessages() {
        DeviceStatusService service = mock(DeviceStatusService.class);
        DeviceStatusIngestor ingestor = newIngestor(service, 10, 10);
        ingestor.start();
        try {
            ingestor.onHeartbeat("dev-1", "{not-json");
            ingestor.onHeartbeat("dev-1", heartbeatJson("dev-2", "col-1", true, 111L));
            ingestor.onHeartbeat("dev-1", heartbeatJson("dev-1", "  ", true, 111L));
            ingestor.onHeartbeat("dev-1", "{\"deviceId\":\"dev-1\",\"collectorId\":\"col-1\"}");
            ingestor.onCollectorStatus("col-1", collectorStatusJson("col-2", "ONLINE", "CONNECTED", 1L));
            ingestor.onCollectorStatus("col-1", collectorStatusJson("col-1", "BROKEN", "CONNECTED", 1L));
            ingestor.onCollectorStatus("col-1", collectorStatusJson("col-1", "ONLINE", "CONNECTED", 0L));
            ingestor.onCollectorStatus(null, collectorStatusJson("col-1", "ONLINE", "CONNECTED", 1L));

            Thread.sleep(150L);
            verifyNoInteractions(service);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            ingestor.stop();
        }
    }

    @Test
    void mergesPendingHeartbeatsPerDeviceToLatest() throws Exception {
        DeviceStatusService service = mock(DeviceStatusService.class);
        List<List<HeartbeatUpdate>> batches = new CopyOnWriteArrayList<>();
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch applied = new CountDownLatch(2);
        doAnswer(invocation -> {
            List<HeartbeatUpdate> batch = invocation.getArgument(0);
            batches.add(List.copyOf(batch));
            if (batches.size() == 1) {
                firstEntered.countDown();
                releaseFirst.await(2, TimeUnit.SECONDS);
            }
            applied.countDown();
            return null;
        }).when(service).applyHeartbeats(anyList());

        DeviceStatusIngestor ingestor = newIngestor(service, 100, 10);
        ingestor.start();
        try {
            ingestor.onHeartbeat("dev-1", heartbeatJson("dev-1", "col-1", true, 111L));
            assertThat(firstEntered.await(2, TimeUnit.SECONDS)).isTrue();

            ingestor.onHeartbeat("dev-1", heartbeatJson("dev-1", "col-1", true, 222L));
            ingestor.onHeartbeat("dev-1", heartbeatJson("dev-1", "col-1", false, null));
            releaseFirst.countDown();

            assertThat(applied.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(batches).hasSize(2);
            HeartbeatUpdate first = batches.get(0).get(0);
            assertThat(first.deviceId()).isEqualTo("dev-1");
            assertThat(first.reachable()).isTrue();
            assertThat(first.lastCollectSuccessAt()).isEqualTo(toLocalDateTime(111L));

            assertThat(batches.get(1)).hasSize(1);
            HeartbeatUpdate latest = batches.get(1).get(0);
            assertThat(latest.deviceId()).isEqualTo("dev-1");
            assertThat(latest.reachable()).isFalse();
            assertThat(latest.lastCollectSuccessAt()).isNull();
        } finally {
            releaseFirst.countDown();
            ingestor.stop();
        }
    }

    @Test
    void recoversAfterQueueFullDropsHeartbeat() throws Exception {
        DeviceStatusService service = mock(DeviceStatusService.class);
        List<List<HeartbeatUpdate>> batches = new CopyOnWriteArrayList<>();
        CountDownLatch firstEntered = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);
        CountDownLatch firstTwoApplied = new CountDownLatch(2);
        CountDownLatch thirdApplied = new CountDownLatch(1);
        doAnswer(invocation -> {
            List<HeartbeatUpdate> batch = invocation.getArgument(0);
            batches.add(List.copyOf(batch));
            if (batches.size() == 1) {
                firstEntered.countDown();
                releaseFirst.await(2, TimeUnit.SECONDS);
            }
            firstTwoApplied.countDown();
            if (batches.size() == 3) {
                thirdApplied.countDown();
            }
            return null;
        }).when(service).applyHeartbeats(anyList());

        DeviceStatusIngestor ingestor = newIngestor(service, 1, 10);
        ingestor.start();
        try {
            ingestor.onHeartbeat("dev-1", heartbeatJson("dev-1", "col-1", true, 1L));
            assertThat(firstEntered.await(2, TimeUnit.SECONDS)).isTrue();

            ingestor.onHeartbeat("dev-x", heartbeatJson("dev-x", "col-1", true, 10L));
            ingestor.onHeartbeat("dev-y", heartbeatJson("dev-y", "col-1", true, 20L));
            releaseFirst.countDown();

            assertThat(firstTwoApplied.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(batches).hasSize(2);
            assertThat(batches.get(1)).extracting(HeartbeatUpdate::deviceId).containsExactly("dev-x");

            ingestor.onHeartbeat("dev-y", heartbeatJson("dev-y", "col-1", false, null));
            assertThat(thirdApplied.await(3, TimeUnit.SECONDS)).isTrue();
            assertThat(batches).hasSize(3);
            assertThat(batches.get(2)).extracting(HeartbeatUpdate::deviceId).containsExactly("dev-y");
            assertThat(batches.get(2).get(0).reachable()).isFalse();
        } finally {
            releaseFirst.countDown();
            ingestor.stop();
        }
    }

    @Test
    void forwardsValidCollectorStatus() throws Exception {
        DeviceStatusService service = mock(DeviceStatusService.class);
        CountDownLatch latch = new CountDownLatch(1);
        List<CollectorStatusEvent> events = new CopyOnWriteArrayList<>();
        doAnswer(invocation -> {
            events.add(invocation.getArgument(0));
            latch.countDown();
            return null;
        }).when(service).handleCollectorStatus(org.mockito.ArgumentMatchers.any());

        DeviceStatusIngestor ingestor = newIngestor(service, 10, 10);
        ingestor.start();
        try {
            long before = System.currentTimeMillis();
            ingestor.onCollectorStatus("col-1", collectorStatusJson("col-1", "offline", "lwt", 12345L));
            assertThat(latch.await(2, TimeUnit.SECONDS)).isTrue();
            assertThat(events).hasSize(1);
            CollectorStatusEvent event = events.get(0);
            assertThat(event.collectorId()).isEqualTo("col-1");
            assertThat(event.status()).isEqualTo("OFFLINE");
            assertThat(event.reason()).isEqualTo("lwt");
            assertThat(event.statusTimestamp()).isEqualTo(12345L);
            assertThat(event.receivedAt()).isNotNull();
            long receivedEpoch = event.receivedAt().atZone(ZONE).toInstant().toEpochMilli();
            assertThat(receivedEpoch).isGreaterThanOrEqualTo(before - 1000L);
            verify(service).handleCollectorStatus(event);
        } finally {
            ingestor.stop();
        }
    }

    private DeviceStatusIngestor newIngestor(DeviceStatusService service, int capacity, int batchSize) {
        DeviceStatusProperties properties = new DeviceStatusProperties();
        properties.setQueueCapacity(capacity);
        properties.setBatchSize(batchSize);
        return new DeviceStatusIngestor(objectMapper, service, properties);
    }

    private String heartbeatJson(String deviceId, String collectorId, boolean reachable, Long lastSuccess) {
        return "{\"deviceId\":\"" + deviceId + "\",\"collectorId\":\"" + collectorId
                + "\",\"timestamp\":" + System.currentTimeMillis()
                + ",\"modbusReachable\":" + reachable
                + ",\"lastCollectSuccessAt\":" + lastSuccess + "}";
    }

    private String collectorStatusJson(String collectorId, String status, String reason, long timestamp) {
        return "{\"collectorId\":\"" + collectorId + "\",\"status\":\"" + status
                + "\",\"reason\":\"" + reason + "\",\"timestamp\":" + timestamp + "}";
    }

    private LocalDateTime toLocalDateTime(long epochMs) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(epochMs), ZONE);
    }
}
