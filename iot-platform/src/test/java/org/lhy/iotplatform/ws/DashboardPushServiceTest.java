package org.lhy.iotplatform.ws;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.dto.command.CommandStatusResponse;
import org.lhy.iotplatform.dto.dashboard.DeviceStatusPayload;
import org.lhy.iotplatform.dto.dashboard.RealtimeDataItem;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DashboardPushServiceTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private DashboardSessionRegistry registry;
    private ThreadPoolTaskExecutor executor;
    private ObjectMapper objectMapper;
    private DashboardPushService pushService;

    @BeforeEach
    void setUp() {
        registry = mock(DashboardSessionRegistry.class);
        objectMapper = new ObjectMapper().findAndRegisterModules();
        executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(100);
        executor.initialize();
        pushService = new DashboardPushService(registry, objectMapper, executor);
    }

    @AfterEach
    void tearDown() {
        executor.shutdown();
    }

    @Test
    void skipsSerializationWhenNoSessionConnected() {
        when(registry.size()).thenReturn(0);

        pushService.pushData(List.of(item("dev-1", 1.0)));

        verify(registry, never()).all();
    }

    @Test
    void deliversOnlyToMatchingSessions() throws Exception {
        DashboardSession matched = session(true);
        DashboardSession unmatched = session(false);
        when(registry.size()).thenReturn(2);
        when(registry.all()).thenReturn(List.of(matched, unmatched));
        CountDownLatch latch = new CountDownLatch(1);
        captureSend(matched, latch);

        pushService.pushData(List.of(item("dev-1", 23.5)));

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        verify(unmatched, never()).send(anyString());
    }

    @Test
    void groupsDataByDeviceId() throws Exception {
        DashboardSession session = session(true);
        when(registry.size()).thenReturn(1);
        when(registry.all()).thenReturn(List.of(session));
        CountDownLatch latch = new CountDownLatch(2);
        List<String> sent = captureSend(session, latch);

        pushService.pushData(List.of(item("dev-1", 1.0), item("dev-2", 2.0), item("dev-1", 3.0)));

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(sent).hasSize(2);
        JsonNode first = objectMapper.readTree(sent.get(0));
        JsonNode second = objectMapper.readTree(sent.get(1));
        assertThat(first.get("type").asText()).isEqualTo("data");
        assertThat(first.get("payload").get("deviceId").asText()).isEqualTo("dev-1");
        assertThat(first.get("payload").get("items")).hasSize(2);
        assertThat(second.get("payload").get("deviceId").asText()).isEqualTo("dev-2");
        assertThat(second.get("payload").get("items")).hasSize(1);
    }

    @Test
    void deviceStatusUsesChangedAtAsTimestamp() throws Exception {
        DashboardSession session = session(true);
        when(registry.size()).thenReturn(1);
        when(registry.all()).thenReturn(List.of(session));
        CountDownLatch latch = new CountDownLatch(1);
        List<String> sent = captureSend(session, latch);
        LocalDateTime changedAt = LocalDateTime.of(2026, 12, 22, 20, 0, 0);

        pushService.pushDeviceStatus(new DeviceStatusPayload("dev-1", true, true, null, "col-1", changedAt));

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        JsonNode node = objectMapper.readTree(sent.get(0));
        assertThat(node.get("type").asText()).isEqualTo("device_status");
        assertThat(node.get("timestamp").asLong())
                .isEqualTo(changedAt.atZone(ZONE).toInstant().toEpochMilli());
        assertThat(node.get("payload").get("online").asBoolean()).isTrue();
    }

    @Test
    void commandStatusReusesRestDto() throws Exception {
        DashboardSession session = session(true);
        when(registry.size()).thenReturn(1);
        when(registry.all()).thenReturn(List.of(session));
        CountDownLatch latch = new CountDownLatch(1);
        List<String> sent = captureSend(session, latch);
        CommandStatusResponse command = new CommandStatusResponse("cmd-1", "dev-1", "p1",
                BigDecimal.valueOf(42), "SUCCESS", 1, 2, null, null, false,
                LocalDateTime.now(ZONE), null, LocalDateTime.now(ZONE), null);

        pushService.pushCommandStatus(command, LocalDateTime.now(ZONE));

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
        JsonNode node = objectMapper.readTree(sent.get(0));
        assertThat(node.get("type").asText()).isEqualTo("command_status");
        assertThat(node.get("payload").get("commandId").asText()).isEqualTo("cmd-1");
        assertThat(node.get("payload").get("status").asText()).isEqualTo("SUCCESS");
    }

    @Test
    void countsDropsWhenExecutorRejectsTask() {
        DashboardSession session = session(true);
        when(registry.size()).thenReturn(1);
        when(registry.all()).thenReturn(List.of(session));
        executor.shutdown();

        pushService.pushData(List.of(item("dev-1", 1.0)));

        assertThat(pushService.droppedCount()).isEqualTo(1);
    }

    @Test
    void nullAndEmptyPayloadsAreIgnored() {
        when(registry.size()).thenReturn(1);

        pushService.pushData(null);
        pushService.pushData(List.of());
        pushService.pushDeviceStatus(null);
        pushService.pushCommandStatus(null, LocalDateTime.now(ZONE));

        verify(registry, never()).all();
    }

    @Test
    void slowSessionDoesNotBlockDeliveryToOthers() throws Exception {
        ThreadPoolTaskExecutor twoThreads = new ThreadPoolTaskExecutor();
        twoThreads.setCorePoolSize(2);
        twoThreads.setMaxPoolSize(2);
        twoThreads.setQueueCapacity(100);
        twoThreads.initialize();
        try {
            DashboardPushService service = new DashboardPushService(registry, objectMapper, twoThreads);
            DashboardSession slow = session(true);
            DashboardSession fast = session(true);
            CountDownLatch slowStarted = new CountDownLatch(1);
            CountDownLatch release = new CountDownLatch(1);
            doAnswer(invocation -> {
                slowStarted.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return null;
            }).when(slow).send(anyString());
            CountDownLatch fastDone = new CountDownLatch(1);
            captureSend(fast, fastDone);
            when(registry.size()).thenReturn(2);
            when(registry.all()).thenReturn(List.of(slow, fast));

            service.pushData(List.of(item("dev-1", 1.0)));

            assertThat(slowStarted.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(fastDone.await(5, TimeUnit.SECONDS)).isTrue();
            release.countDown();
        } finally {
            twoThreads.shutdown();
        }
    }

    private DashboardSession session(boolean matches) {
        DashboardSession session = mock(DashboardSession.class);
        when(session.matches(any(DashboardTopic.class), any())).thenReturn(matches);
        return session;
    }

    private List<String> captureSend(DashboardSession session, CountDownLatch latch) {
        List<String> sent = Collections.synchronizedList(new ArrayList<>());
        doAnswer(invocation -> {
            sent.add(invocation.getArgument(0));
            latch.countDown();
            return null;
        }).when(session).send(anyString());
        return sent;
    }

    private RealtimeDataItem item(String deviceId, double value) {
        LocalDateTime now = LocalDateTime.now(ZONE);
        return new RealtimeDataItem(deviceId, "temperature", value, now, now);
    }
}