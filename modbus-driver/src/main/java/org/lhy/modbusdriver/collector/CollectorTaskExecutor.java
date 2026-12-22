package org.lhy.modbusdriver.collector;

import com.intelligt.modbus.jlibmodbus.master.ModbusMaster;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.modbusdriver.collector.DeviceConnectionManager.AccessResult;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.PointConfig;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.TaskConfig;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class CollectorTaskExecutor {

    private final DeviceConnectionManager connectionManager;
    private final MqttGateway mqttGateway;
    private final DeviceHealthTracker healthTracker;

    public void execute(TaskRuntime runtime) {
        if (!runtime.isActive()) {
            return;
        }
        if (!runtime.tryAcquire()) {
            log.debug("任务 {} 上一轮仍未结束，跳过本轮", runtime.taskName());
            return;
        }

        try {
            if (!runtime.isActive()) {
                return;
            }
            String deviceId = runtime.device().deviceId();
            AccessResult<List<PointValue>> result;
            try {
                result = connectionManager.execute(runtime.device(), master -> readAndDecode(runtime, master));
            } catch (Exception e) {
                healthTracker.recordFailure(deviceId);
                log.warn("任务 {} 采集失败 device={}: {}",
                        runtime.taskName(), deviceId, e.toString());
                return;
            }
            if (!result.executed()) {
                if (result.deviceUnreachable()) {
                    healthTracker.recordFailure(deviceId);
                }
                return;
            }
            healthTracker.recordSuccess(deviceId, System.currentTimeMillis());

            List<PointValue> values = result.value();
            if (values == null || values.isEmpty() || !runtime.isActive()) {
                return;
            }
            // 一次采集批次共享同一事件时间，重投时 payload 保持不变以支撑幂等去重
            long collectedAtMs = System.currentTimeMillis();
            for (PointValue value : values) {
                mqttGateway.publishData(deviceId, value.pointKey(), value.value(), collectedAtMs);
            }
            log.debug("任务 {} generation={} 本轮采集 {} 个点位",
                    runtime.taskName(), runtime.generation(), values.size());
        } finally {
            runtime.release();
        }
    }

    private List<PointValue> readAndDecode(TaskRuntime runtime, ModbusMaster master) throws Exception {
        TaskConfig task = runtime.task();
        int[] registers = master.readHoldingRegisters(
                runtime.device().slaveId(), task.startAddress(), task.registerCount());

        List<PointValue> values = new ArrayList<>(runtime.points().size());
        for (PointConfig point : runtime.points()) {
            int offset = point.registerAddress() - task.startAddress();
            try {
                double value = PointDecoder.decode(registers, offset, point);
                values.add(new PointValue(point.pointKey(), value));
            } catch (Exception e) {
                log.warn("点位解码失败 device={} task={} point={}: {}",
                        runtime.device().deviceId(), runtime.taskName(), point.pointKey(), e.toString());
            }
        }
        return values;
    }

    private record PointValue(String pointKey, double value) {
    }
}
