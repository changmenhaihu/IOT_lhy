package org.lhy.iotplatform;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.eclipse.paho.client.mqttv3.MqttClient;
import org.eclipse.paho.client.mqttv3.MqttConnectOptions;
import org.eclipse.paho.client.mqttv3.MqttMessage;
import org.eclipse.paho.client.mqttv3.persist.MemoryPersistence;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.dto.command.CommandAckEvent;
import org.lhy.iotplatform.dto.management.CollectionTaskRequest;
import org.lhy.iotplatform.dto.management.DeviceCreateRequest;
import org.lhy.iotplatform.dto.management.DevicePointCreateRequest;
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
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class DeviceCommandIntegrationTest extends AbstractIntegrationTest {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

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

    private final List<String> createdDeviceIds = new ArrayList<>();
    private final Map<String, BlockingQueue<String>> commandQueues = new HashMap<>();
    private MqttClient mqttClient;

    @AfterEach
    void cleanup() throws Exception {
        if (mqttClient != null) {
            try {
                if (mqttClient.isConnected()) {
                    mqttClient.disconnect();
                }
            } catch (Exception ignored) {
                // 忽略清理异常
            }
            try {
                mqttClient.close();
            } catch (Exception ignored) {
                // 忽略清理异常
            }
            mqttClient = null;
        }
        commandQueues.clear();
        for (String deviceId : createdDeviceIds) {
            try {
                jdbcTemplate.update("DELETE FROM device_command WHERE device_id = ?", deviceId);
            } catch (Exception ignored) {
                // 忽略清理异常
            }
            try {
                deviceManagementService.deleteDevice(deviceId, true);
            } catch (Exception ignored) {
                // 已删除或已清理
            }
        }
        createdDeviceIds.clear();
    }

    @Test
    void sendCommandReturns202PublishesToMqttAndCompletesOnSuccessAck() throws Exception {
        String adminToken = login("admin", "admin123");
        String deviceId = setupWritableDevice();
        BlockingQueue<String> commands = subscribeCommands(deviceId);

        JsonNode accepted = postControl(adminToken, deviceId, "p1", 55, 202);
        String commandId = accepted.get("commandId").asText();
        assertThat(commandId).isNotBlank();
        assertThat(accepted.get("deviceId").asText()).isEqualTo(deviceId);
        assertThat(accepted.get("pointKey").asText()).isEqualTo("p1");
        assertThat(accepted.get("value").asInt()).isEqualTo(55);
        assertThat(accepted.get("status").asText()).isEqualTo("SENT");
        assertThat(accepted.get("attempt").asInt()).isEqualTo(1);
        assertThat(accepted.get("topic").asText()).isEqualTo("device/" + deviceId + "/cmd");

        JsonNode cmd = awaitJson(commands, Duration.ofSeconds(5));
        assertThat(cmd.get("commandId").asText()).isEqualTo(commandId);
        assertThat(cmd.get("pointKey").asText()).isEqualTo("p1");
        assertThat(cmd.get("value").asInt()).isEqualTo(55);
        assertThat(cmd.get("attempt").asInt()).isEqualTo(1);
        assertThat(cmd.get("issuedAt").asLong()).isPositive();
        assertThat(cmd.get("expiresAt").asLong()).isGreaterThan(cmd.get("issuedAt").asLong());

        JsonNode sent = getCommand(adminToken, commandId, 200);
        assertThat(sent.get("status").asText()).isEqualTo("SENT");
        assertThat(sent.get("attempt").asInt()).isEqualTo(1);
        assertThat(sent.get("maxAttempts").asInt()).isEqualTo(2);
        assertThat(sent.get("lateAck").asBoolean()).isFalse();
        assertThat(sent.get("lastSentAt").isNull()).isFalse();
        assertThat(sent.get("createdAt").isNull()).isFalse();
        assertThat(sent.get("errorCode").isNull()).isTrue();
        assertThat(sent.get("ackedAt").isNull()).isTrue();
        assertThat(sent.get("timeoutAt").isNull()).isTrue();
        assertThat(sent.get("value").asInt()).isEqualTo(55);

        publishAck(deviceId, commandId, "SUCCESS", null, null, false, 1);
        JsonNode success = awaitCommand(adminToken, commandId,
                c -> "SUCCESS".equals(c.get("status").asText()), Duration.ofSeconds(3));
        assertThat(success).isNotNull();
        assertThat(success.get("attempt").asInt()).isEqualTo(1);
        assertThat(success.get("lateAck").asBoolean()).isFalse();
        assertThat(success.get("ackedAt").isNull()).isFalse();
        assertThat(success.get("timeoutAt").isNull()).isTrue();
        assertThat(success.get("errorCode").isNull()).isTrue();
        String ackedAt = success.get("ackedAt").asText();

        publishAck(deviceId, commandId, "FAILED", "MODBUS_IO_ERROR", "重复迟到回执", true, 1);
        Thread.sleep(300L);
        JsonNode unchanged = getCommand(adminToken, commandId, 200);
        assertThat(unchanged.get("status").asText()).isEqualTo("SUCCESS");
        assertThat(unchanged.get("ackedAt").asText()).isEqualTo(ackedAt);
        assertThat(unchanged.get("errorCode").isNull()).isTrue();
        assertThat(commands.poll(1500, TimeUnit.MILLISECONDS)).as("终态指令不应再重发").isNull();
    }

    @Test
    void noAckRetriesTimesOutAndLateSuccessAckOverwritesStatus() throws Exception {
        String adminToken = login("admin", "admin123");
        String deviceId = setupWritableDevice();
        BlockingQueue<String> commands = subscribeCommands(deviceId);

        String commandId = postControl(adminToken, deviceId, "p1", 7, 202).get("commandId").asText();

        JsonNode first = awaitJson(commands, Duration.ofSeconds(5));
        assertThat(first.get("commandId").asText()).isEqualTo(commandId);
        assertThat(first.get("attempt").asInt()).isEqualTo(1);
        long expiresAt = first.get("expiresAt").asLong();

        JsonNode second = awaitJson(commands, Duration.ofSeconds(5));
        assertThat(second.get("commandId").asText()).isEqualTo(commandId);
        assertThat(second.get("attempt").asInt()).isEqualTo(2);
        assertThat(second.get("pointKey").asText()).isEqualTo("p1");
        assertThat(second.get("value").asInt()).isEqualTo(7);
        assertThat(second.get("expiresAt").asLong()).isEqualTo(expiresAt);

        JsonNode timeout = awaitCommand(adminToken, commandId,
                c -> "TIMEOUT".equals(c.get("status").asText()), Duration.ofSeconds(5));
        assertThat(timeout).isNotNull();
        assertThat(timeout.get("attempt").asInt()).isEqualTo(2);
        assertThat(timeout.get("errorCode").asText()).isEqualTo("ACK_TIMEOUT");
        assertThat(timeout.get("errorMessage").asText()).contains("未收到设备执行回执");
        assertThat(timeout.get("timeoutAt").isNull()).isFalse();
        assertThat(timeout.get("ackedAt").isNull()).isTrue();
        assertThat(timeout.get("lateAck").asBoolean()).isFalse();
        String timeoutAt = timeout.get("timeoutAt").asText();

        publishAck(deviceId, commandId, "SUCCESS", null, null, false, 1);
        JsonNode late = awaitCommand(adminToken, commandId,
                c -> "SUCCESS".equals(c.get("status").asText()), Duration.ofSeconds(3));
        assertThat(late).isNotNull();
        assertThat(late.get("attempt").asInt()).isEqualTo(2);
        assertThat(late.get("lateAck").asBoolean()).isTrue();
        assertThat(late.get("timeoutAt").asText()).isEqualTo(timeoutAt);
        assertThat(late.get("ackedAt").isNull()).isFalse();
        assertThat(late.get("errorCode").isNull()).isTrue();
        assertThat(late.get("errorMessage").isNull()).isTrue();

        assertThat(commands.poll(1500, TimeUnit.MILLISECONDS)).as("超时指令不应再重发").isNull();
    }

    @Test
    void retryableFailureIsRecordedAndRetriedUntilSuccess() throws Exception {
        String adminToken = login("admin", "admin123");
        String deviceId = setupWritableDevice();
        BlockingQueue<String> commands = subscribeCommands(deviceId);

        String commandId = postControl(adminToken, deviceId, "p1", 12, 202).get("commandId").asText();
        JsonNode first = awaitJson(commands, Duration.ofSeconds(5));
        assertThat(first.get("attempt").asInt()).isEqualTo(1);

        publishAck(deviceId, commandId, "FAILED", "DEVICE_UNREACHABLE", "设备 Modbus 不可达", true, 1);
        JsonNode recorded = awaitCommand(adminToken, commandId,
                c -> "SENT".equals(c.get("status").asText())
                        && "DEVICE_UNREACHABLE".equals(c.get("errorCode").asText()),
                Duration.ofSeconds(2));
        assertThat(recorded).isNotNull();
        assertThat(recorded.get("errorMessage").asText()).isEqualTo("设备 Modbus 不可达");

        JsonNode second = awaitJson(commands, Duration.ofSeconds(5));
        assertThat(second.get("commandId").asText()).isEqualTo(commandId);
        assertThat(second.get("attempt").asInt()).isEqualTo(2);

        publishAck(deviceId, commandId, "SUCCESS", null, null, false, 2);
        JsonNode success = awaitCommand(adminToken, commandId,
                c -> "SUCCESS".equals(c.get("status").asText()), Duration.ofSeconds(3));
        assertThat(success).isNotNull();
        assertThat(success.get("attempt").asInt()).isEqualTo(2);
        assertThat(success.get("lateAck").asBoolean()).isFalse();
        assertThat(success.get("errorCode").isNull()).isTrue();
        assertThat(success.get("errorMessage").isNull()).isTrue();
    }

    @Test
    void permanentFailureIsTerminalWithoutRetry() throws Exception {
        String adminToken = login("admin", "admin123");
        String deviceId = setupWritableDevice();
        BlockingQueue<String> commands = subscribeCommands(deviceId);

        String commandId = postControl(adminToken, deviceId, "p1", 3, 202).get("commandId").asText();
        JsonNode first = awaitJson(commands, Duration.ofSeconds(5));
        assertThat(first.get("attempt").asInt()).isEqualTo(1);

        publishAck(deviceId, commandId, "FAILED", "POINT_READONLY", "点位只读", false, 1);
        JsonNode failed = awaitCommand(adminToken, commandId,
                c -> "FAILED".equals(c.get("status").asText()), Duration.ofSeconds(3));
        assertThat(failed).isNotNull();
        assertThat(failed.get("attempt").asInt()).isEqualTo(1);
        assertThat(failed.get("errorCode").asText()).isEqualTo("POINT_READONLY");
        assertThat(failed.get("errorMessage").asText()).isEqualTo("点位只读");
        assertThat(failed.get("ackedAt").isNull()).isFalse();
        assertThat(failed.get("timeoutAt").isNull()).isTrue();
        assertThat(failed.get("lateAck").asBoolean()).isFalse();
        assertThat(commands.poll(1500, TimeUnit.MILLISECONDS)).as("永久失败指令不应重试").isNull();
    }

    @Test
    void ackStateMachineIgnoresStaleAndUnknownAcksAndFailsAtMaxAttempts() throws Exception {
        String adminToken = login("admin", "admin123");
        String deviceId = setupWritableDevice();
        BlockingQueue<String> commands = subscribeCommands(deviceId);

        String commandId = postControl(adminToken, deviceId, "p1", 9, 202).get("commandId").asText();
        awaitJson(commands, Duration.ofSeconds(5));

        deviceCommandService.applyAck(new CommandAckEvent(commandId, "other-device", "SUCCESS",
                null, null, false, 1, "col-test", nowZoned()));
        JsonNode stillSent = getCommand(adminToken, commandId, 200);
        assertThat(stillSent.get("status").asText()).isEqualTo("SENT");
        assertThat(stillSent.get("attempt").asInt()).isEqualTo(1);

        deviceCommandService.applyAck(new CommandAckEvent(commandId, deviceId, "FAILED",
                "CHANNEL_BUSY", "设备采集通道忙", true, 1, "col-test", nowZoned()));
        JsonNode afterRetryable = getCommand(adminToken, commandId, 200);
        assertThat(afterRetryable.get("status").asText()).isEqualTo("SENT");
        assertThat(afterRetryable.get("errorCode").asText()).isEqualTo("CHANNEL_BUSY");

        JsonNode second = awaitJson(commands, Duration.ofSeconds(5));
        assertThat(second.get("attempt").asInt()).isEqualTo(2);
        JsonNode attemptTwo = awaitCommand(adminToken, commandId,
                c -> c.get("attempt").asInt() == 2, Duration.ofSeconds(2));
        assertThat(attemptTwo).isNotNull();
        assertThat(attemptTwo.get("status").asText()).isEqualTo("SENT");

        deviceCommandService.applyAck(new CommandAckEvent(commandId, deviceId, "FAILED",
                "STALE_FAILURE", "旧尝试失败", false, 1, "col-test", nowZoned()));
        JsonNode afterStale = getCommand(adminToken, commandId, 200);
        assertThat(afterStale.get("status").asText()).isEqualTo("SENT");
        assertThat(afterStale.get("attempt").asInt()).isEqualTo(2);
        assertThat(afterStale.get("errorCode").asText()).isEqualTo("CHANNEL_BUSY");

        deviceCommandService.applyAck(new CommandAckEvent(commandId, deviceId, "FAILED",
                "DEVICE_UNREACHABLE", "设备 Modbus 不可达", true, 2, "col-test", nowZoned()));
        JsonNode failed = getCommand(adminToken, commandId, 200);
        assertThat(failed.get("status").asText()).isEqualTo("FAILED");
        assertThat(failed.get("attempt").asInt()).isEqualTo(2);
        assertThat(failed.get("errorCode").asText()).isEqualTo("DEVICE_UNREACHABLE");
        assertThat(failed.get("errorMessage").asText()).isEqualTo("设备 Modbus 不可达");
        assertThat(failed.get("ackedAt").isNull()).isFalse();
        assertThat(failed.get("lateAck").asBoolean()).isFalse();
        assertThat(commands.poll(1500, TimeUnit.MILLISECONDS)).as("已达最大尝试次数不应再重试").isNull();
    }

    @Test
    void controlAuthValidationAndLookupBoundaries() throws Exception {
        String adminToken = login("admin", "admin123");
        String deviceId = createDevice();
        addPoint(deviceId, "rw", 0, true, true);
        addPoint(deviceId, "ro", 1, false, true);
        addPoint(deviceId, "rw-uncovered", 20, true, true);
        addTask(deviceId, 0, 10);
        BlockingQueue<String> commands = subscribeCommands(deviceId);

        mockMvc.perform(post("/api/devices/{deviceId}/points/{pointKey}/control", deviceId, "rw")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("value", 1))))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/commands/{commandId}", UUID.randomUUID().toString()))
                .andExpect(status().isUnauthorized());

        MvcResult notFound = mockMvc.perform(get("/api/commands/{commandId}", UUID.randomUUID().toString())
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isNotFound())
                .andReturn();
        assertThat(body(notFound).get("message").asText()).contains("控制指令不存在");

        JsonNode ro = postControl(adminToken, deviceId, "ro", 1, 409);
        assertThat(ro.get("message").asText()).contains("点位不可写");
        JsonNode uncovered = postControl(adminToken, deviceId, "rw-uncovered", 1, 409);
        assertThat(uncovered.get("message").asText()).contains("未被启用的采集任务覆盖");
        JsonNode invalid = postControl(adminToken, deviceId, "rw", 70000, 400);
        assertThat(invalid.get("message").asText()).contains("超出 UINT16 范围");
        mockMvc.perform(post("/api/devices/{deviceId}/points/{pointKey}/control", deviceId, "rw")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        MvcResult unknownPoint = mockMvc.perform(post("/api/devices/{deviceId}/points/{pointKey}/control",
                        deviceId, "missing")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("value", 1))))
                .andExpect(status().isNotFound())
                .andReturn();
        assertThat(body(unknownPoint).get("message").asText()).isNotBlank();

        String username = "cmd-op-" + shortId();
        long userId = createUser(adminToken, username, "Oper1234");
        long operatorRoleId = findRoleId(adminToken, "operator");
        try {
            mockMvc.perform(put("/api/users/{userId}/roles", userId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("roleIds", List.of(operatorRoleId)))))
                    .andExpect(status().isNoContent());
            String operatorToken = login(username, "Oper1234");
            JsonNode accepted = postControl(operatorToken, deviceId, "rw", 42, 202);
            String commandId = accepted.get("commandId").asText();
            JsonNode cmd = awaitJson(commands, Duration.ofSeconds(5));
            assertThat(cmd.get("commandId").asText()).isEqualTo(commandId);
            JsonNode status = getCommand(operatorToken, commandId, 200);
            assertThat(status.get("status").asText()).isEqualTo("SENT");
            publishAck(deviceId, commandId, "SUCCESS", null, null, false, 1);
            JsonNode success = awaitCommand(operatorToken, commandId,
                    c -> "SUCCESS".equals(c.get("status").asText()), Duration.ofSeconds(3));
            assertThat(success).isNotNull();
        } finally {
            mockMvc.perform(delete("/api/users/{userId}", userId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());
        }
    }

    private String setupWritableDevice() {
        String deviceId = createDevice();
        addPoint(deviceId, "p1", 0, true, true);
        addTask(deviceId, 0, 10);
        return deviceId;
    }

    private String createDevice() {
        String deviceId = "cmd-" + shortId();
        deviceManagementService.createDevice(new DeviceCreateRequest(
                deviceId, "指令测试设备", "MODBUS_TCP", "127.0.0.1", 502, 1, true, null));
        createdDeviceIds.add(deviceId);
        return deviceId;
    }

    private void addPoint(String deviceId, String pointKey, int address, boolean writable, boolean enabled) {
        deviceManagementService.createPoint(deviceId, new DevicePointCreateRequest(
                pointKey, "点位-" + pointKey, address, 1, "UINT16", "ABCD",
                BigDecimal.ONE, BigDecimal.ZERO, null, writable, enabled));
    }

    private void addTask(String deviceId, int startAddress, int registerCount) {
        deviceManagementService.createTask(deviceId, new CollectionTaskRequest(
                "task-" + shortId(), startAddress, registerCount, 1000, true, null));
    }

    private BlockingQueue<String> subscribeCommands(String deviceId) throws Exception {
        BlockingQueue<String> queue = new LinkedBlockingQueue<>();
        commandQueues.put(deviceId, queue);
        mqtt().subscribe("device/" + deviceId + "/cmd", 1,
                (topic, message) -> queue.offer(new String(message.getPayload(), StandardCharsets.UTF_8)));
        return queue;
    }

    private JsonNode postControl(String token, String deviceId, String pointKey, Object value,
                                 int expectedStatus) throws Exception {
        MvcResult result = mockMvc.perform(
                        post("/api/devices/{deviceId}/points/{pointKey}/control", deviceId, pointKey)
                                .header("Authorization", "Bearer " + token)
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(json(Map.of("value", value))))
                .andExpect(status().is(expectedStatus))
                .andReturn();
        return body(result);
    }

    private JsonNode getCommand(String token, String commandId, int expectedStatus) throws Exception {
        MvcResult result = mockMvc.perform(get("/api/commands/{commandId}", commandId)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().is(expectedStatus))
                .andReturn();
        return body(result);
    }

    private JsonNode awaitCommand(String token, String commandId, Predicate<JsonNode> condition,
                                  Duration timeout) throws Exception {
        long deadline = System.nanoTime() + timeout.toNanos();
        JsonNode current;
        while (System.nanoTime() < deadline) {
            current = getCommand(token, commandId, 200);
            if (condition.test(current)) {
                return current;
            }
            Thread.sleep(50L);
        }
        return null;
    }

    private void publishAck(String deviceId, String commandId, String status, String errorCode,
                            String errorMessage, boolean retryable, int attempt) throws Exception {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("commandId", commandId);
        payload.put("deviceId", deviceId);
        payload.put("status", status);
        payload.put("errorCode", errorCode);
        payload.put("errorMessage", errorMessage);
        payload.put("retryable", retryable);
        payload.put("attempt", attempt);
        payload.put("collectorId", "col-test");
        payload.put("timestamp", System.currentTimeMillis());
        byte[] bytes = objectMapper.writeValueAsBytes(payload);
        MqttMessage message = new MqttMessage(bytes);
        message.setQos(1);
        message.setRetained(false);
        mqtt().publish("device/" + deviceId + "/cmd/ack", message);
    }

    private MqttClient mqtt() throws Exception {
        if (mqttClient == null) {
            mqttClient = new MqttClient(
                    "tcp://" + EMQX.getHost() + ":" + EMQX.getMappedPort(1883),
                    "cmd-it-" + shortId(),
                    new MemoryPersistence());
            MqttConnectOptions options = new MqttConnectOptions();
            options.setCleanSession(true);
            options.setAutomaticReconnect(false);
            mqttClient.connect(options);
        }
        return mqttClient;
    }

    private JsonNode awaitJson(BlockingQueue<String> queue, Duration timeout) throws Exception {
        String payload = queue.poll(timeout.toMillis(), TimeUnit.MILLISECONDS);
        assertThat(payload).as("等待 MQTT 消息超时").isNotNull();
        return objectMapper.readTree(payload);
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        return body(result).get("token").asText();
    }

    private long createUser(String adminToken, String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "password", password, "nickname", "指令测试用户"))))
                .andExpect(status().isCreated())
                .andReturn();
        return body(result).get("id").asLong();
    }

    private long findRoleId(String adminToken, String roleKey) throws Exception {
        JsonNode roles = body(mockMvc.perform(get("/api/roles")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn()).get("records");
        for (JsonNode role : roles) {
            if (roleKey.equals(role.get("roleKey").asText())) {
                return role.get("id").asLong();
            }
        }
        throw new AssertionError("未找到角色: " + roleKey);
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private JsonNode body(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        // 统一成功响应信封 {code,message,data,timestamp}：解包 data 供断言使用；错误体 ApiError（code 非 0）原样返回
        if (root.isObject() && root.path("code").asInt(-1) == 0 && root.has("data")) {
            return root.get("data");
        }
        return root;
    }

    private LocalDateTime nowZoned() {
        return LocalDateTime.now(ZONE).truncatedTo(ChronoUnit.MILLIS);
    }

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
