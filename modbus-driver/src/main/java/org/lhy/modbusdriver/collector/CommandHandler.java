package org.lhy.modbusdriver.collector;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.intelligt.modbus.jlibmodbus.exception.ModbusIOException;
import com.intelligt.modbus.jlibmodbus.exception.ModbusProtocolException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.modbusdriver.collector.DeviceConnectionManager.AccessResult;
import org.lhy.modbusdriver.config.CollectorProperties;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.PointConfig;
import org.lhy.modbusdriver.dto.command.CommandAck;
import org.lhy.modbusdriver.dto.command.PointControlCommand;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Comparator;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Slf4j
@Component
@RequiredArgsConstructor
public class CommandHandler {

    private static final int MAX_ERROR_MESSAGE_LENGTH = 255;
    private static final int MAX_CACHED_ACKS = 4096;

    private final TaskRegistry taskRegistry;
    private final DeviceConnectionManager connectionManager;
    private final MqttGateway mqttGateway;
    private final CollectorProperties properties;
    private final ObjectMapper objectMapper;

    private final ConcurrentHashMap<String, CachedAck> cachedAcks = new ConcurrentHashMap<>();

    public void handle(String deviceId, String payload) {
        if (deviceId == null || deviceId.isBlank() || payload == null) {
            log.warn("忽略无效控制指令 deviceId={}", deviceId);
            return;
        }
        PointControlCommand command = parse(payload);
        if (command == null) {
            return;
        }

        String commandId = command.commandId().trim();
        String pointKey = command.pointKey().trim();
        int attempt = command.attempt();
        long now = System.currentTimeMillis();

        CachedAck cached = cachedAcks.get(commandId);
        if (cached != null) {
            if (now - cached.cachedAt() <= ttlMs()) {
                log.info("命中控制指令幂等缓存，跳过重复写入 device={} commandId={} point={} "
                                + "cachedStatus={} attempt={}",
                        deviceId, commandId, pointKey, cached.status(), attempt);
                sendAck(new CommandAck(commandId, deviceId, cached.status(), cached.errorCode(),
                        cached.errorMessage(), cached.retryable(), attempt));
                return;
            }
            cachedAcks.remove(commandId, cached);
        }

        if (now > command.expiresAt()) {
            log.warn("控制指令已过期，拒绝执行 device={} commandId={} point={} expiresAt={}",
                    deviceId, commandId, pointKey, command.expiresAt());
            fail(commandId, deviceId, attempt, "COMMAND_EXPIRED", "控制指令已过期", false, true);
            return;
        }

        TaskRegistry.PointBinding binding = taskRegistry.findPoint(deviceId, pointKey);
        if (binding == null) {
            log.warn("设备 {} 点位 {} 不存在或未被采集任务覆盖，拒绝控制指令 commandId={}",
                    deviceId, pointKey, commandId);
            fail(commandId, deviceId, attempt, "POINT_NOT_FOUND", "点位不存在或未被采集任务覆盖", false, true);
            return;
        }
        PointConfig point = binding.point();
        if (!point.writable()) {
            log.warn("点位只读，拒绝控制指令 device={} commandId={} point={}",
                    deviceId, commandId, pointKey);
            fail(commandId, deviceId, attempt, "POINT_READONLY", "点位只读", false, true);
            return;
        }

        int[] registers;
        try {
            registers = PointEncoder.encode(command.value(), point);
        } catch (IllegalArgumentException e) {
            String message = e.getMessage() == null || e.getMessage().isBlank()
                    ? "控制值非法" : e.getMessage();
            log.warn("控制指令值无效 device={} commandId={} point={} value={}: {}",
                    deviceId, commandId, pointKey, command.value(), message);
            fail(commandId, deviceId, attempt, "INVALID_VALUE", message, false, true);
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
                if (result.deviceUnreachable()) {
                    log.warn("设备不可达，控制指令未执行 device={} commandId={} point={}",
                            deviceId, commandId, pointKey);
                    fail(commandId, deviceId, attempt, "DEVICE_UNREACHABLE", "设备 Modbus 不可达", true, false);
                } else {
                    log.warn("采集通道忙，控制指令未执行 device={} commandId={} point={}",
                            deviceId, commandId, pointKey);
                    fail(commandId, deviceId, attempt, "CHANNEL_BUSY", "设备采集通道忙", true, false);
                }
                return;
            }
            log.info("写入点位成功 device={} commandId={} point={} address={} dataType={} registers={} "
                            + "value={} attempt={}",
                    deviceId, commandId, pointKey, address, point.dataType(),
                    Arrays.toString(registers), command.value(), attempt);
            CommandAck ack = CommandAck.success(commandId, deviceId, attempt);
            cache(commandId, ack, System.currentTimeMillis());
            sendAck(ack);
        } catch (ModbusIOException e) {
            log.error("写入点位通信异常 device={} commandId={} point={} address={} value={}: {}",
                    deviceId, commandId, pointKey, address, command.value(), e.toString());
            fail(commandId, deviceId, attempt, "MODBUS_IO_ERROR", "Modbus 通信异常: " + e.getMessage(), true, false);
        } catch (ModbusProtocolException e) {
            log.error("写入点位协议异常 device={} commandId={} point={} address={} value={}: {}",
                    deviceId, commandId, pointKey, address, command.value(), e.toString());
            fail(commandId, deviceId, attempt, "MODBUS_PROTOCOL_ERROR", "Modbus 协议异常: " + e.getMessage(),
                    false, false);
        } catch (Exception e) {
            log.error("写入点位失败 device={} commandId={} point={} address={} value={}: {}",
                    deviceId, commandId, pointKey, address, command.value(), e.toString());
            fail(commandId, deviceId, attempt, "INTERNAL_ERROR", "内部错误: " + e.getMessage(), false, false);
        }
    }

    private void fail(String commandId, String deviceId, int attempt, String errorCode,
                      String errorMessage, boolean retryable, boolean cacheOutcome) {
        String message = errorMessage == null || errorMessage.isBlank() ? errorCode : errorMessage;
        if (message.length() > MAX_ERROR_MESSAGE_LENGTH) {
            message = message.substring(0, MAX_ERROR_MESSAGE_LENGTH);
        }
        CommandAck ack = CommandAck.failure(commandId, deviceId, attempt, errorCode, message, retryable);
        if (cacheOutcome) {
            cache(commandId, ack, System.currentTimeMillis());
        }
        sendAck(ack);
    }

    private void cache(String commandId, CommandAck ack, long now) {
        pruneCacheIfNeeded(now);
        cachedAcks.put(commandId, new CachedAck(ack.status(), ack.errorCode(), ack.errorMessage(),
                ack.retryable(), now));
    }

    private void pruneCacheIfNeeded(long now) {
        if (cachedAcks.size() < MAX_CACHED_ACKS) {
            return;
        }
        long ttl = ttlMs();
        cachedAcks.entrySet().removeIf(entry -> now - entry.getValue().cachedAt() > ttl);
        int overflow = cachedAcks.size() - MAX_CACHED_ACKS + 1;
        if (overflow <= 0) {
            return;
        }
        cachedAcks.entrySet().stream()
                .sorted(Comparator.comparingLong(entry -> entry.getValue().cachedAt()))
                .limit(overflow)
                .map(Map.Entry::getKey)
                .toList()
                .forEach(cachedAcks::remove);
    }

    private long ttlMs() {
        return Math.max(1L, properties.getCommandDedupTtlMs());
    }

    private void sendAck(CommandAck ack) {
        mqttGateway.publishCommandAck(ack);
    }

    private PointControlCommand parse(String payload) {
        try {
            PointControlCommand command = objectMapper.readValue(payload, PointControlCommand.class);
            if (command == null) {
                log.warn("控制指令为空 payload={}", payload);
                return null;
            }
            if (command.commandId() == null || command.commandId().isBlank()) {
                log.warn("控制指令缺少 commandId，忽略 payload={}", payload);
                return null;
            }
            if (command.pointKey() == null || command.pointKey().isBlank()
                    || command.value() == null
                    || command.attempt() == null || command.attempt() < 1
                    || command.expiresAt() == null || command.expiresAt() <= 0) {
                log.warn("控制指令缺少必要字段 commandId={}", command.commandId());
                return null;
            }
            return command;
        } catch (Exception e) {
            log.warn("控制指令格式错误 payload={}", payload);
            return null;
        }
    }

    private record CachedAck(
            String status,
            String errorCode,
            String errorMessage,
            boolean retryable,
            long cachedAt
    ) {
    }
}
