package org.lhy.modbusdriver.collector;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.modbusdriver.collector.DeviceConnectionManager.AccessResult;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class CommandHandler {

    private final TaskRegistry taskRegistry;
    private final DeviceConnectionManager connectionManager;

    public void handle(String deviceId, String payload) {
        int value;
        try {
            value = Integer.parseInt(payload.trim());
        } catch (Exception e) {
            log.warn("控制指令格式错误 device={} payload={}", deviceId, payload);
            return;
        }
        if (value < 0 || value > 65535) {
            log.warn("控制指令超出 16 位寄存器范围 device={} value={}", deviceId, value);
            return;
        }

        TaskRuntime task = taskRegistry.findFirstTask(deviceId);
        if (task == null) {
            log.warn("设备 {} 没有可用的采集任务，忽略控制指令", deviceId);
            return;
        }

        int address = task.task().startAddress();
        try {
            AccessResult<Void> result = connectionManager.execute(task.device(), master -> {
                master.writeSingleRegister(task.device().slaveId(), address, value);
                return null;
            });
            if (!result.executed()) {
                log.warn("设备 {} 采集通道忙或未连接，控制指令未执行", deviceId);
                return;
            }
            log.info("写入寄存器成功 device={} address={} value={}", deviceId, address, value);
        } catch (Exception e) {
            log.error("写入寄存器失败 device={} address={} value={}: {}",
                    deviceId, address, value, e.toString());
        }
    }
}
