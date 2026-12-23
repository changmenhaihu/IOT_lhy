package org.lhy.iotplatform.ws;

import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.dto.command.CommandStatusResponse;
import org.lhy.iotplatform.dto.dashboard.DeviceStatusPayload;
import org.lhy.iotplatform.entity.DeviceData;
import org.lhy.iotplatform.event.CommandStatusChangedEvent;
import org.lhy.iotplatform.event.DeviceStatusChangedEvent;
import org.lhy.iotplatform.event.RealtimeDataEvent;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.transaction.event.TransactionalEventListenerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * 事件桥接的事务语义：AFTER_COMMIT 提交后才推、回滚不推、无事务 fallback 立即执行。
 * <p>用真实 Spring 事件机制 + 事务同步管理器模拟提交/回滚，推送服务以 mock 断言。</p>
 */
class DashboardEventListenerTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(TransactionalEventListenerFactory.class)
            .withBean(DashboardPushService.class, () -> mock(DashboardPushService.class))
            .withUserConfiguration(DashboardEventListener.class);

    @Test
    void rolledBackTransactionDoesNotPush() {
        runner.run(context -> {
            DashboardPushService push = context.getBean(DashboardPushService.class);
            TransactionSynchronizationManager.initSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(true);
            try {
                publishAllThree(context);

                List<TransactionSynchronization> syncs =
                        TransactionSynchronizationManager.getSynchronizations();
                assertThat(syncs).isNotEmpty();
                verifyNoInteractions(push);

                syncs.forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));

                verifyNoInteractions(push);
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
                TransactionSynchronizationManager.setActualTransactionActive(false);
            }
        });
    }

    @Test
    void committedTransactionPushesOnlyAfterCommit() {
        runner.run(context -> {
            DashboardPushService push = context.getBean(DashboardPushService.class);
            DeviceStatusPayload payload = statusPayload();
            CommandStatusResponse command = command();
            LocalDateTime changedAt = LocalDateTime.now(ZONE);
            TransactionSynchronizationManager.initSynchronization();
            TransactionSynchronizationManager.setActualTransactionActive(true);
            try {
                context.publishEvent(new RealtimeDataEvent(List.of(data("dev-1"))));
                context.publishEvent(new DeviceStatusChangedEvent(payload));
                context.publishEvent(new CommandStatusChangedEvent(command, changedAt));
                verifyNoInteractions(push);

                TransactionSynchronizationManager.getSynchronizations()
                        .forEach(sync -> sync.afterCompletion(TransactionSynchronization.STATUS_COMMITTED));

                verify(push).pushData(argThat(items ->
                        items.size() == 1 && "dev-1".equals(items.get(0).deviceId())));
                verify(push).pushDeviceStatus(eq(payload));
                verify(push).pushCommandStatus(eq(command), eq(changedAt));
            } finally {
                TransactionSynchronizationManager.clearSynchronization();
                TransactionSynchronizationManager.setActualTransactionActive(false);
            }
        });
    }

    @Test
    void withoutTransactionFallbackExecutesImmediately() {
        runner.run(context -> {
            DashboardPushService push = context.getBean(DashboardPushService.class);

            context.publishEvent(new RealtimeDataEvent(List.of(data("dev-1"))));

            verify(push).pushData(argThat(items ->
                    items.size() == 1 && "dev-1".equals(items.get(0).deviceId())));
        });
    }

    private void publishAllThree(org.springframework.context.ApplicationContext context) {
        context.publishEvent(new RealtimeDataEvent(List.of(data("dev-1"))));
        context.publishEvent(new DeviceStatusChangedEvent(statusPayload()));
        context.publishEvent(new CommandStatusChangedEvent(command(), LocalDateTime.now(ZONE)));
    }

    private static DeviceData data(String deviceId) {
        DeviceData data = new DeviceData();
        data.setDeviceId(deviceId);
        data.setPointKey("temperature");
        data.setMetricValue(23.5);
        data.setEventTime(LocalDateTime.now(ZONE));
        data.setReceivedAt(LocalDateTime.now(ZONE));
        return data;
    }

    private static DeviceStatusPayload statusPayload() {
        return new DeviceStatusPayload("dev-1", true, true, null, "col-1", LocalDateTime.now(ZONE));
    }

    private static CommandStatusResponse command() {
        return new CommandStatusResponse("cmd-1", "dev-1", "temperature",
                BigDecimal.valueOf(42), "SUCCESS", 1, 2, null, null, false,
                LocalDateTime.now(ZONE), null, LocalDateTime.now(ZONE), null);
    }
}