package org.lhy.modbusdriver.collector;

import org.junit.jupiter.api.Test;
import org.lhy.modbusdriver.collector.DeviceConnectionManager.AccessResult;
import org.lhy.modbusdriver.collector.DeviceHealthTracker.DeviceHealth;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.DeviceConfig;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.PointConfig;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.TaskConfig;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class CollectorTaskExecutorTest {

    @Test
    void recordsSuccessWhenCollectionExecutes() throws Exception {
        DeviceConnectionManager connectionManager = mock(DeviceConnectionManager.class);
        MqttGateway mqttGateway = mock(MqttGateway.class);
        DeviceHealthTracker healthTracker = new DeviceHealthTracker();
        CollectorTaskExecutor executor = new CollectorTaskExecutor(connectionManager, mqttGateway, healthTracker);
        doReturn(AccessResult.ok(List.of())).when(connectionManager).execute(any(DeviceConfig.class), any());

        long before = System.currentTimeMillis();
        executor.execute(runtime("dev-1"));

        DeviceHealth health = healthTracker.snapshot("dev-1");
        assertThat(health.modbusReachable()).isTrue();
        assertThat(health.lastCollectSuccessAt()).isGreaterThanOrEqualTo(before);
        verify(mqttGateway, never()).publishData(anyString(), anyString(), anyDouble(), anyLong());
    }

    @Test
    void marksFailureWhenConnectionUnreachableOrActionThrows() throws Exception {
        DeviceConnectionManager connectionManager = mock(DeviceConnectionManager.class);
        MqttGateway mqttGateway = mock(MqttGateway.class);
        DeviceHealthTracker healthTracker = new DeviceHealthTracker();
        CollectorTaskExecutor executor = new CollectorTaskExecutor(connectionManager, mqttGateway, healthTracker);

        doReturn(AccessResult.unreachable()).when(connectionManager).execute(any(DeviceConfig.class), any());
        executor.execute(runtime("dev-1"));
        DeviceHealth unreachable = healthTracker.snapshot("dev-1");
        assertThat(unreachable.modbusReachable()).isFalse();
        assertThat(unreachable.lastCollectSuccessAt()).isNull();

        healthTracker.recordSuccess("dev-1", 500L);
        doThrow(new Exception("modbus io failure")).when(connectionManager).execute(any(DeviceConfig.class), any());
        executor.execute(runtime("dev-1"));
        DeviceHealth failed = healthTracker.snapshot("dev-1");
        assertThat(failed.modbusReachable()).isFalse();
        assertThat(failed.lastCollectSuccessAt()).isEqualTo(500L);
    }

    @Test
    void busyChannelSkipDoesNotChangeHealth() throws Exception {
        DeviceConnectionManager connectionManager = mock(DeviceConnectionManager.class);
        MqttGateway mqttGateway = mock(MqttGateway.class);
        DeviceHealthTracker healthTracker = new DeviceHealthTracker();
        CollectorTaskExecutor executor = new CollectorTaskExecutor(connectionManager, mqttGateway, healthTracker);
        healthTracker.recordSuccess("dev-1", 700L);
        doReturn(AccessResult.skipped()).when(connectionManager).execute(any(DeviceConfig.class), any());

        executor.execute(runtime("dev-1"));

        DeviceHealth health = healthTracker.snapshot("dev-1");
        assertThat(health.modbusReachable()).isTrue();
        assertThat(health.lastCollectSuccessAt()).isEqualTo(700L);
    }

    private TaskRuntime runtime(String deviceId) {
        PointConfig point = new PointConfig("p", 0, 1, "UINT16", "ABCD",
                BigDecimal.ONE, BigDecimal.ZERO, false);
        TaskConfig task = new TaskConfig(1L, "task-1", 0, 1, 1000);
        DeviceConfig device = new DeviceConfig(deviceId, "MODBUS_TCP", "127.0.0.1", 502, 1,
                List.of(point), List.of(task));
        return new TaskRuntime(1L, "task-1", device, task, List.of(point), "sig", 1L);
    }
}
