package org.lhy.modbusdriver.collector;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.modbusdriver.collector.DeviceConnectionManager.AccessResult;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.PointConfig;
import org.lhy.modbusdriver.dto.command.PointControlCommand;
import org.springframework.stereotype.Component;

import java.util.Arrays;

@Slf4j
@Component
@RequiredArgsConstructor
public class CommandHandler {

    private final TaskRegistry taskRegistry;
    private final DeviceConnectionManager connectionManager;
    private final ObjectMapper objectMapper;

    public void handle(String deviceId, String payload) {
        PointControlCommand command = parse(payload);
        if (command == null) {
            return;
        }

        String pointKey = command.pointKey().trim();
        TaskRegistry.PointBinding binding = taskRegistry.findPoint(deviceId, pointKey);
        if (binding == null) {
            log.warn("设备 {} 点位 {} 不存在或未被采集任务覆盖，忽略控制指令", deviceId, pointKey);
            return;
        }
        PointConfig point = binding.point();
        if (!point.writable()) {
            log.warn("点位只读，拒绝控制指令 device={} point={}", deviceId, pointKey);
            return;
        }

        int[] registers;
        try {
            registers = PointEncoder.encode(command.value(), point);
        } catch (IllegalArgumentException e) {
            log.warn("控制指令值无效 device={} point={} value={}: {}",
                    deviceId, pointKey, command.value(), e.getMessage());
            return;
        }

        int address = point.registerAddress();
        try {
            AccessResult<Void> result = connectionManager.execute(binding.task().device(), master -> {
                int slaveId = binding.task().device().slaveId();
                if (registers.length == 1) {
                    master.writeSingleRegister(slaveId, address, registers[0]);
                } else {
                    master.writeMultipleRegisters(slaveId, address, registers);
                }
                return null;
            });
            if (!result.executed()) {
                log.warn("设备 {} 采集通道忙或未连接，控制指令未执行 point={}", deviceId, pointKey);
                return;
            }
            log.info("写入点位成功 device={} point={} address={} dataType={} registers={} value={}",
                    deviceId, pointKey, address, point.dataType(),
                    Arrays.toString(registers), command.value());
        } catch (Exception e) {
            log.error("写入点位失败 device={} point={} address={} value={}: {}",
                    deviceId, pointKey, address, command.value(), e.toString());
        }
    }

    private PointControlCommand parse(String payload) {
        try {
            PointControlCommand command = objectMapper.readValue(payload, PointControlCommand.class);
            if (command == null || command.pointKey() == null || command.pointKey().isBlank()
                    || command.value() == null) {
                log.warn("控制指令缺少 pointKey 或 value payload={}", payload);
                return null;
            }
            return command;
        } catch (Exception e) {
            log.warn("控制指令格式错误 payload={}", payload);
            return null;
        }
    }
}
