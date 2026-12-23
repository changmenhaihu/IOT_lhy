package org.lhy.iotplatform.ws;

import lombok.RequiredArgsConstructor;
import org.lhy.iotplatform.dto.dashboard.RealtimeDataItem;
import org.lhy.iotplatform.entity.DeviceData;
import org.lhy.iotplatform.event.CommandStatusChangedEvent;
import org.lhy.iotplatform.event.DeviceStatusChangedEvent;
import org.lhy.iotplatform.event.RealtimeDataEvent;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.List;

/**
 * 业务事件到看板推送的桥接。
 * <p>统一 AFTER_COMMIT：状态翻转在事务内发布，提交后才推，避免「推了却回滚」；
 * fallbackExecution=true 保证无事务场景（入库 flush 已提交、指令扫描）照常执行。</p>
 */
@Component
@RequiredArgsConstructor
public class DashboardEventListener {

    private final DashboardPushService pushService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onRealtimeData(RealtimeDataEvent event) {
        List<RealtimeDataItem> items = event.items().stream()
                .map(DashboardEventListener::toItem)
                .toList();
        pushService.pushData(items);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onDeviceStatus(DeviceStatusChangedEvent event) {
        pushService.pushDeviceStatus(event.payload());
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onCommandStatus(CommandStatusChangedEvent event) {
        pushService.pushCommandStatus(event.command(), event.changedAt());
    }

    private static RealtimeDataItem toItem(DeviceData data) {
        return new RealtimeDataItem(data.getDeviceId(), data.getPointKey(), data.getMetricValue(),
                data.getEventTime(), data.getReceivedAt());
    }
}