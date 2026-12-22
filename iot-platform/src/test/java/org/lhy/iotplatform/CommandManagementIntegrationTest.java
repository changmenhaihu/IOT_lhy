package org.lhy.iotplatform;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.config.CommandProperties;
import org.lhy.iotplatform.config.OfflinePolicy;
import org.lhy.iotplatform.dto.command.CommandAckEvent;
import org.lhy.iotplatform.dto.command.CommandStatusResponse;
import org.lhy.iotplatform.dto.control.PointControlResponse;
import org.lhy.iotplatform.dto.management.CollectionTaskRequest;
import org.lhy.iotplatform.dto.management.DeviceCreateRequest;
import org.lhy.iotplatform.dto.management.DevicePointCreateRequest;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.entity.Device;
import org.lhy.iotplatform.exception.ApiException;
import org.lhy.iotplatform.mapper.DeviceMapper;
import org.lhy.iotplatform.service.DeviceCommandService;
import org.lhy.iotplatform.service.DeviceManagementService;
import org.lhy.iotplatform.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class CommandManagementIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private DeviceManagementService deviceManagementService;
    @Autowired
    private DeviceCommandService deviceCommandService;
    @Autowired
    private DeviceMapper deviceMapper;
    @Autowired
    private CommandProperties commandProperties;

    private final List<String> createdDeviceIds = new ArrayList<>();
    private OfflinePolicy originalPolicy;

    @AfterEach
    void cleanup() {
        if (originalPolicy != null) {
            commandProperties.setOfflinePolicy(originalPolicy);
            originalPolicy = null;
        }
        for (String deviceId : createdDeviceIds) {
            jdbcTemplate.update("DELETE FROM device_command WHERE device_id = ?", deviceId);
            try {
                deviceManagementService.deleteDevice(deviceId, true);
            } catch (Exception ignored) {
                // 已清理
            }
        }
        createdDeviceIds.clear();
    }

    @Test
    void listCommandsFiltersByDeviceAndStatusAndPaginates() {
        String deviceA = setupWritableDevice();
        String deviceB = setupWritableDevice();
        PointControlResponse a1 = deviceCommandService.sendCommand(deviceA, "p1", BigDecimal.valueOf(11));
        PointControlResponse a2 = deviceCommandService.sendCommand(deviceA, "p1", BigDecimal.valueOf(12));
        deviceCommandService.sendCommand(deviceB, "p1", BigDecimal.valueOf(21));

        deviceCommandService.applyAck(new CommandAckEvent(a2.commandId(), deviceA, "SUCCESS",
                null, null, false, 1, "col-test", LocalDateTime.now()));

        PageResult<CommandStatusResponse> all = deviceCommandService.listCommands(PageRequest.of(1, 10), null, null);
        assertThat(all.total()).isGreaterThanOrEqualTo(3);

        PageResult<CommandStatusResponse> byDevice = deviceCommandService.listCommands(PageRequest.of(1, 10), deviceA, null);
        assertThat(byDevice.total()).isEqualTo(2);
        assertThat(byDevice.records()).allMatch(c -> deviceA.equals(c.deviceId()));

        PageResult<CommandStatusResponse> byStatus = deviceCommandService.listCommands(PageRequest.of(1, 10), deviceA, "SENT");
        assertThat(byStatus.total()).isEqualTo(1);
        assertThat(byStatus.records().get(0).commandId()).isEqualTo(a1.commandId());

        PageResult<CommandStatusResponse> paged = deviceCommandService.listCommands(PageRequest.of(1, 1), deviceA, null);
        assertThat(paged.total()).isEqualTo(2);
        assertThat(paged.records()).hasSize(1);
        assertThat(paged.size()).isEqualTo(1);
    }

    @Test
    void cancelOnlySentCommandAndBlockAck() {
        String deviceId = setupWritableDevice();
        PointControlResponse sent = deviceCommandService.sendCommand(deviceId, "p1", BigDecimal.valueOf(31));

        deviceCommandService.cancelCommand(sent.commandId());
        CommandStatusResponse cancelled = deviceCommandService.getCommand(sent.commandId());
        assertThat(cancelled.status()).isEqualTo("CANCELLED");
        assertThat(cancelled.errorCode()).isEqualTo("CANCELLED");

        // 取消后 ACK 不应改变终态
        deviceCommandService.applyAck(new CommandAckEvent(sent.commandId(), deviceId, "SUCCESS",
                null, null, false, 1, "col-test", LocalDateTime.now()));
        assertThat(deviceCommandService.getCommand(sent.commandId()).status()).isEqualTo("CANCELLED");

        // 重复取消应冲突
        assertThatThrownBy(() -> deviceCommandService.cancelCommand(sent.commandId()))
                .isInstanceOf(ApiException.class);

        // 未知指令取消应 404
        assertThatThrownBy(() -> deviceCommandService.cancelCommand("not-exist-" + UUID.randomUUID()))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void retryCreatesNewCommandIdAndRejectsNonTerminal() {
        String deviceId = setupWritableDevice();
        PointControlResponse original = deviceCommandService.sendCommand(deviceId, "p1", BigDecimal.valueOf(41));

        // SENT 状态不可重试
        assertThatThrownBy(() -> deviceCommandService.retryCommand(original.commandId()))
                .isInstanceOf(ApiException.class);

        deviceCommandService.cancelCommand(original.commandId());
        PointControlResponse retried = deviceCommandService.retryCommand(original.commandId());
        assertThat(retried.commandId()).isNotEqualTo(original.commandId());
        assertThat(retried.deviceId()).isEqualTo(deviceId);
        assertThat(retried.pointKey()).isEqualTo("p1");
        assertThat(retried.value()).isEqualByComparingTo(BigDecimal.valueOf(41));
        assertThat(retried.status()).isEqualTo("SENT");
        assertThat(deviceCommandService.getCommand(original.commandId()).status()).isEqualTo("CANCELLED");
    }

    @Test
    void strictPolicyRejectsOfflineDeviceAndLenientAllows() {
        String deviceId = setupWritableDevice();
        originalPolicy = commandProperties.getOfflinePolicy();

        // 设备初始离线；strict 模式快速拒绝
        commandProperties.setOfflinePolicy(OfflinePolicy.STRICT);
        assertThatThrownBy(() -> deviceCommandService.sendCommand(deviceId, "p1", BigDecimal.valueOf(51)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("设备离线");

        // lenient 模式放行
        commandProperties.setOfflinePolicy(OfflinePolicy.LENIENT);
        PointControlResponse accepted = deviceCommandService.sendCommand(deviceId, "p1", BigDecimal.valueOf(52));
        assertThat(accepted.status()).isEqualTo("SENT");

        // strict 模式设备在线时放行
        Device device = deviceMapper.selectOne(
                new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<Device>()
                        .eq(Device::getDeviceId, deviceId));
        device.setOnline(true);
        deviceMapper.updateById(device);
        commandProperties.setOfflinePolicy(OfflinePolicy.STRICT);
        PointControlResponse onlineAccepted = deviceCommandService.sendCommand(deviceId, "p1", BigDecimal.valueOf(53));
        assertThat(onlineAccepted.status()).isEqualTo("SENT");
    }

    @Test
    void restEndpointsForListCancelAndRetry() throws Exception {
        String adminToken = login("admin", "admin123");
        String deviceId = setupWritableDevice();

        MvcResult created = mockMvc.perform(post("/api/devices/{deviceId}/points/{pointKey}/control",
                        deviceId, "p1")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("value", 61))))
                .andExpect(status().isAccepted())
                .andReturn();
        String commandId = body(created).get("commandId").asText();

        MvcResult listed = mockMvc.perform(get("/api/commands")
                        .param("deviceId", deviceId)
                        .param("page", "1").param("size", "10")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode listBody = body(listed);
        assertThat(listBody.get("total").asInt()).isEqualTo(1);
        assertThat(listBody.get("records").get(0).get("commandId").asText()).isEqualTo(commandId);

        MvcResult cancelled = mockMvc.perform(post("/api/commands/{commandId}/cancel", commandId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(body(cancelled).get("status").asText()).isEqualTo("CANCELLED");

        MvcResult retried = mockMvc.perform(post("/api/commands/{commandId}/retry", commandId)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isAccepted())
                .andReturn();
        assertThat(body(retried).get("commandId").asText()).isNotEqualTo(commandId);
    }

    private String setupWritableDevice() {
        String deviceId = "mgmt-" + UUID.randomUUID().toString().substring(0, 8);
        deviceManagementService.createDevice(new DeviceCreateRequest(
                deviceId, "管理测试设备", "MODBUS_TCP", "127.0.0.1", 502, 1, true, null));
        createdDeviceIds.add(deviceId);
        deviceManagementService.createPoint(deviceId, new DevicePointCreateRequest(
                "p1", "点位-p1", 0, 1, "UINT16", "ABCD",
                BigDecimal.ONE, BigDecimal.ZERO, null, true, true));
        deviceManagementService.createTask(deviceId, new CollectionTaskRequest(
                "task-" + UUID.randomUUID().toString().substring(0, 8), 0, 10, 1000, true, null));
        return deviceId;
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).get("token").asText();
    }

    private JsonNode body(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        if (root.isObject() && root.path("code").asInt(-1) == 0 && root.has("data")) {
            return root.get("data");
        }
        return root;
    }
}
