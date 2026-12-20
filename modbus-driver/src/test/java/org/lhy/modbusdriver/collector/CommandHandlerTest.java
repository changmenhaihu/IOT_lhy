package org.lhy.modbusdriver.collector;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.intelligt.modbus.jlibmodbus.exception.ModbusIOException;
import com.intelligt.modbus.jlibmodbus.exception.ModbusProtocolException;
import com.intelligt.modbus.jlibmodbus.master.ModbusMaster;
import com.intelligt.modbus.jlibmodbus.utils.ModbusExceptionCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.lhy.modbusdriver.collector.DeviceConnectionManager.AccessResult;
import org.lhy.modbusdriver.config.CollectorProperties;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.DeviceConfig;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.PointConfig;
import org.lhy.modbusdriver.dto.collector.CollectorConfigResponse.TaskConfig;
import org.lhy.modbusdriver.dto.command.CommandAck;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class CommandHandlerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private TaskRegistry taskRegistry;
    private DeviceConnectionManager connectionManager;
    private MqttGateway mqttGateway;
    private CollectorProperties properties;
    private CommandHandler handler;
    private TaskRuntime runtime;
    private ModbusMaster master;

    @BeforeEach
    void setUp() {
        taskRegistry = mock(TaskRegistry.class);
        connectionManager = mock(DeviceConnectionManager.class);
        mqttGateway = mock(MqttGateway.class);
        properties = new CollectorProperties();
        master = mock(ModbusMaster.class);
        handler = new CommandHandler(taskRegistry, connectionManager, mqttGateway, properties, objectMapper);
    }

    @Test
    void writesSingleRegisterPublishesAckAndDedupesRetry() throws Exception {
        PointConfig point = point("p1", 10, 1, "UINT16", true);
        stubPoint(point);
        stubWriteOk();

        String expiresAt = String.valueOf(System.currentTimeMillis() + 60000);
        handler.handle("dev-1", payload("cmd-1", "p1", 55, 1, expiresAt));
        handler.handle("dev-1", payload("cmd-1", "p1", 55, 2, expiresAt));

        verify(master, times(1)).writeSingleRegister(1, 10, 55);
        verify(connectionManager, times(1)).execute(any(DeviceConfig.class), any());
        ArgumentCaptor<CommandAck> captor = ArgumentCaptor.forClass(CommandAck.class);
        verify(mqttGateway, times(2)).publishCommandAck(captor.capture());
        List<CommandAck> acks = captor.getAllValues();
        assertThat(acks.get(0)).isEqualTo(new CommandAck("cmd-1", "dev-1", "SUCCESS", null, null, false, 1));
        assertThat(acks.get(1)).isEqualTo(new CommandAck("cmd-1", "dev-1", "SUCCESS", null, null, false, 2));
    }

    @Test
    void writesMultipleRegistersFor32BitPoint() throws Exception {
        PointConfig point = point("p32", 20, 2, "UINT32", true);
        stubPoint(point);
        stubWriteOk();

        handler.handle("dev-1", payload("cmd-32", "p32", 100, 1, futureExpires()));

        verify(master).writeMultipleRegisters(1, 20, new int[]{0, 100});
        ArgumentCaptor<CommandAck> captor = ArgumentCaptor.forClass(CommandAck.class);
        verify(mqttGateway).publishCommandAck(captor.capture());
        assertThat(captor.getValue().status()).isEqualTo("SUCCESS");
        assertThat(captor.getValue().attempt()).isEqualTo(1);
    }

    @Test
    void rejectsMissingPointAndCachesPermanentFailure() throws Exception {
        handler.handle("dev-1", payload("cmd-missing", "p1", 1, 1, futureExpires()));
        handler.handle("dev-1", payload("cmd-missing", "p1", 1, 2, futureExpires()));

        verify(taskRegistry, times(1)).findPoint("dev-1", "p1");
        verifyNoInteractions(connectionManager);
        ArgumentCaptor<CommandAck> captor = ArgumentCaptor.forClass(CommandAck.class);
        verify(mqttGateway, times(2)).publishCommandAck(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(ack -> {
            assertThat(ack.status()).isEqualTo("FAILED");
            assertThat(ack.errorCode()).isEqualTo("POINT_NOT_FOUND");
            assertThat(ack.retryable()).isFalse();
        });
        assertThat(captor.getAllValues()).extracting(CommandAck::attempt).containsExactly(1, 2);
    }

    @Test
    void rejectsReadonlyPointAndCachesPermanentFailure() throws Exception {
        PointConfig point = point("p1", 10, 1, "UINT16", false);
        stubPoint(point);

        handler.handle("dev-1", payload("cmd-readonly", "p1", 1, 1, futureExpires()));
        handler.handle("dev-1", payload("cmd-readonly", "p1", 1, 2, futureExpires()));

        verify(taskRegistry, times(1)).findPoint("dev-1", "p1");
        verifyNoInteractions(connectionManager);
        ArgumentCaptor<CommandAck> captor = ArgumentCaptor.forClass(CommandAck.class);
        verify(mqttGateway, times(2)).publishCommandAck(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(ack -> {
            assertThat(ack.status()).isEqualTo("FAILED");
            assertThat(ack.errorCode()).isEqualTo("POINT_READONLY");
            assertThat(ack.retryable()).isFalse();
        });
    }

    @Test
    void rejectsInvalidValueAndCachesPermanentFailure() throws Exception {
        PointConfig point = point("p1", 10, 1, "UINT16", true);
        stubPoint(point);

        handler.handle("dev-1", payload("cmd-invalid", "p1", 70000, 1, futureExpires()));
        handler.handle("dev-1", payload("cmd-invalid", "p1", 70000, 2, futureExpires()));

        verify(connectionManager, never()).execute(any(DeviceConfig.class), any());
        ArgumentCaptor<CommandAck> captor = ArgumentCaptor.forClass(CommandAck.class);
        verify(mqttGateway, times(2)).publishCommandAck(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(ack -> {
            assertThat(ack.status()).isEqualTo("FAILED");
            assertThat(ack.errorCode()).isEqualTo("INVALID_VALUE");
            assertThat(ack.errorMessage()).contains("UINT16");
            assertThat(ack.retryable()).isFalse();
        });
    }

    @Test
    void rejectsExpiredCommandWithoutLookingUpPoint() throws Exception {
        String expiredAt = String.valueOf(System.currentTimeMillis() - 1000);

        handler.handle("dev-1", payload("cmd-expired", "p1", 1, 1, expiredAt));
        handler.handle("dev-1", payload("cmd-expired", "p1", 1, 2, expiredAt));

        verifyNoInteractions(taskRegistry, connectionManager);
        ArgumentCaptor<CommandAck> captor = ArgumentCaptor.forClass(CommandAck.class);
        verify(mqttGateway, times(2)).publishCommandAck(captor.capture());
        assertThat(captor.getAllValues()).allSatisfy(ack -> {
            assertThat(ack.status()).isEqualTo("FAILED");
            assertThat(ack.errorCode()).isEqualTo("COMMAND_EXPIRED");
            assertThat(ack.retryable()).isFalse();
        });
    }

    @Test
    void retryableFailuresAreAckedRetryableAndNotCached() throws Exception {
        PointConfig point = point("p1", 10, 1, "UINT16", true);
        stubPoint(point);

        doReturn(AccessResult.unreachable()).when(connectionManager).execute(any(DeviceConfig.class), any());
        handler.handle("dev-1", payload("cmd-unreach", "p1", 1, 1, futureExpires()));
        handler.handle("dev-1", payload("cmd-unreach", "p1", 1, 2, futureExpires()));

        doReturn(AccessResult.skipped()).when(connectionManager).execute(any(DeviceConfig.class), any());
        handler.handle("dev-1", payload("cmd-busy", "p1", 1, 1, futureExpires()));

        doThrow(new ModbusIOException("io down")).when(connectionManager).execute(any(DeviceConfig.class), any());
        handler.handle("dev-1", payload("cmd-io", "p1", 1, 1, futureExpires()));
        handler.handle("dev-1", payload("cmd-io", "p1", 1, 2, futureExpires()));

        verify(connectionManager, times(5)).execute(any(DeviceConfig.class), any());
        ArgumentCaptor<CommandAck> captor = ArgumentCaptor.forClass(CommandAck.class);
        verify(mqttGateway, times(5)).publishCommandAck(captor.capture());
        List<CommandAck> acks = captor.getAllValues();
        assertThat(acks).extracting(CommandAck::errorCode).containsExactly(
                "DEVICE_UNREACHABLE", "DEVICE_UNREACHABLE", "CHANNEL_BUSY",
                "MODBUS_IO_ERROR", "MODBUS_IO_ERROR");
        assertThat(acks).allSatisfy(ack -> {
            assertThat(ack.status()).isEqualTo("FAILED");
            assertThat(ack.retryable()).isTrue();
        });
        assertThat(acks).extracting(CommandAck::attempt).containsExactly(1, 2, 1, 1, 2);
    }

    @Test
    void protocolAndUnexpectedErrorsArePermanentAndNotCached() throws Exception {
        PointConfig point = point("p1", 10, 1, "UINT16", true);
        stubPoint(point);

        doThrow(new ModbusProtocolException(ModbusExceptionCode.ILLEGAL_DATA_ADDRESS))
                .when(connectionManager).execute(any(DeviceConfig.class), any());
        handler.handle("dev-1", payload("cmd-proto", "p1", 1, 1, futureExpires()));
        handler.handle("dev-1", payload("cmd-proto", "p1", 1, 2, futureExpires()));

        doThrow(new IllegalStateException("x".repeat(300)))
                .when(connectionManager).execute(any(DeviceConfig.class), any());
        handler.handle("dev-1", payload("cmd-internal", "p1", 1, 1, futureExpires()));

        verify(connectionManager, times(3)).execute(any(DeviceConfig.class), any());
        ArgumentCaptor<CommandAck> captor = ArgumentCaptor.forClass(CommandAck.class);
        verify(mqttGateway, times(3)).publishCommandAck(captor.capture());
        List<CommandAck> acks = captor.getAllValues();
        assertThat(acks).extracting(CommandAck::errorCode)
                .containsExactly("MODBUS_PROTOCOL_ERROR", "MODBUS_PROTOCOL_ERROR", "INTERNAL_ERROR");
        assertThat(acks).allSatisfy(ack -> {
            assertThat(ack.status()).isEqualTo("FAILED");
            assertThat(ack.retryable()).isFalse();
            assertThat(ack.errorMessage()).isNotBlank();
            assertThat(ack.errorMessage().length()).isLessThanOrEqualTo(255);
        });
    }

    @Test
    void dropsLegacyAndMalformedCommandsWithoutAck() throws Exception {
        Map<String, Object> legacy = new LinkedHashMap<>();
        legacy.put("pointKey", "p1");
        legacy.put("value", 1);
        handler.handle("dev-1", objectMapper.writeValueAsString(legacy));
        handler.handle("dev-1", "not-json");
        handler.handle("dev-1", null);
        Map<String, Object> badAttempt = new LinkedHashMap<>();
        badAttempt.put("commandId", "cmd-bad");
        badAttempt.put("pointKey", "p1");
        badAttempt.put("value", 1);
        badAttempt.put("attempt", 0);
        badAttempt.put("expiresAt", futureExpires());
        handler.handle("dev-1", objectMapper.writeValueAsString(badAttempt));

        verifyNoInteractions(taskRegistry, connectionManager, mqttGateway);
    }

    @Test
    void dedupCacheExpiresAfterTtl() throws Exception {
        properties.setCommandDedupTtlMs(50);
        PointConfig point = point("p1", 10, 1, "UINT16", true);
        stubPoint(point);
        stubWriteOk();

        handler.handle("dev-1", payload("cmd-ttl", "p1", 1, 1, futureExpires()));
        Thread.sleep(120);
        handler.handle("dev-1", payload("cmd-ttl", "p1", 1, 2, futureExpires()));

        verify(connectionManager, times(2)).execute(any(DeviceConfig.class), any());
        verify(master, times(2)).writeSingleRegister(anyInt(), anyInt(), anyInt());
        verify(mqttGateway, times(2)).publishCommandAck(any(CommandAck.class));
    }

    private void stubPoint(PointConfig point) {
        TaskConfig task = new TaskConfig(1L, "task-1", 0, 30, 1000);
        DeviceConfig device = new DeviceConfig("dev-1", "MODBUS_TCP", "127.0.0.1", 502, 1,
                List.of(point), List.of(task));
        runtime = new TaskRuntime(1L, "task-1", device, task, List.of(point), "sig", 1L);
        doReturn(new TaskRegistry.PointBinding(runtime, point))
                .when(taskRegistry).findPoint("dev-1", point.pointKey());
    }

    private void stubWriteOk() throws Exception {
        doAnswer(invocation -> {
            DeviceConnectionManager.ModbusAction<?> action = invocation.getArgument(1);
            action.run(master);
            return AccessResult.ok(null);
        }).when(connectionManager).execute(any(DeviceConfig.class), any());
    }

    private PointConfig point(String pointKey, int address, int registerCount, String dataType, boolean writable) {
        return new PointConfig(pointKey, address, registerCount, dataType, "ABCD",
                BigDecimal.ONE, BigDecimal.ZERO, writable);
    }

    private String payload(String commandId, String pointKey, Object value, int attempt, String expiresAt)
            throws Exception {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("commandId", commandId);
        map.put("pointKey", pointKey);
        map.put("value", value);
        map.put("attempt", attempt);
        map.put("issuedAt", System.currentTimeMillis());
        map.put("expiresAt", Long.parseLong(expiresAt));
        return objectMapper.writeValueAsString(map);
    }

    private String futureExpires() {
        return String.valueOf(System.currentTimeMillis() + 60000);
    }
}
