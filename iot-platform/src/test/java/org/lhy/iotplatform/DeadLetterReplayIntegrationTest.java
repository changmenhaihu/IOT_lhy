package org.lhy.iotplatform;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.config.DeadLetterProperties;
import org.lhy.iotplatform.deadletter.DeadLetterErrorType;
import org.lhy.iotplatform.deadletter.DeadLetterRecord;
import org.lhy.iotplatform.deadletter.DeadLetterStore;
import org.lhy.iotplatform.dto.deadletter.DeadLetterBatchReplayRequest;
import org.lhy.iotplatform.dto.deadletter.DeadLetterBatchReplayResponse;
import org.lhy.iotplatform.dto.deadletter.DeadLetterReplayResponse;
import org.lhy.iotplatform.dto.deadletter.DeadLetterResponse;
import org.lhy.iotplatform.dto.security.PageRequest;
import org.lhy.iotplatform.dto.security.PageResult;
import org.lhy.iotplatform.entity.DeviceDataDeadLetter;
import org.lhy.iotplatform.exception.ApiException;
import org.lhy.iotplatform.mapper.DeviceDataDeadLetterMapper;
import org.lhy.iotplatform.service.DeadLetterService;
import org.lhy.iotplatform.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 死信重放与管理接口集成测试。
 * <p>
 * 重点覆盖"防死信循环"：同键去重、重放失败不新增死信行、额度耗尽熔断、
 * 终态不被入库侧后续失败复活。
 */
@AutoConfigureMockMvc
class DeadLetterReplayIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private DeadLetterService deadLetterService;
    @Autowired
    private DeadLetterStore deadLetterStore;
    @Autowired
    private DeviceDataDeadLetterMapper deadLetterMapper;
    @Autowired
    private DeadLetterProperties deadLetterProperties;

    private final List<String> deviceIds = new ArrayList<>();
    private final List<Long> createdUserIds = new ArrayList<>();
    private Integer originalMaxReplayAttempts;

    @AfterEach
    void cleanup() {
        if (originalMaxReplayAttempts != null) {
            deadLetterProperties.setMaxReplayAttempts(originalMaxReplayAttempts);
            originalMaxReplayAttempts = null;
        }
        for (String deviceId : deviceIds) {
            jdbcTemplate.update("DELETE FROM device_data_dead_letter WHERE device_id = ?", deviceId);
            jdbcTemplate.update("DELETE FROM device_data WHERE device_id = ?", deviceId);
        }
        deviceIds.clear();
        for (Long userId : createdUserIds) {
            jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id = ?", userId);
            jdbcTemplate.update("DELETE FROM sys_user WHERE id = ?", userId);
        }
        createdUserIds.clear();
    }

    @Test
    void upsertKeepsOneRowPerDataKeyAndMaxAttempts() {
        String deviceId = newDeviceId();
        LocalDateTime eventTime = eventTime();

        writeDeadLetter(deviceId, "p1", 1.0, eventTime, 1, DeadLetterErrorType.DATA);
        writeDeadLetter(deviceId, "p1", 1.0, eventTime, 3, DeadLetterErrorType.DATA);
        writeDeadLetter(deviceId, "p1", 1.0, eventTime, 2, DeadLetterErrorType.UNKNOWN);

        assertThat(deadLetterCount(deviceId)).isEqualTo(1);
        DeadLetterResponse row = deadLetterService.listDeadLetters(
                PageRequest.of(1, 10), deviceId, null, null).records().get(0);
        assertThat(row.attempts()).isEqualTo(3);
        assertThat(row.errorType()).isEqualTo("UNKNOWN");
        assertThat(row.status()).isEqualTo("PENDING");
        assertThat(row.replayCount()).isZero();
        assertThat(row.replayable()).isTrue();
    }

    @Test
    void replayResolvesAndRejectsSecondReplay() {
        String deviceId = newDeviceId();
        long id = writeDeadLetter(deviceId, "p1", 42.0, eventTime(), 3, DeadLetterErrorType.DATA);

        DeadLetterReplayResponse result = deadLetterService.replay(id);
        assertThat(result.success()).isTrue();
        assertThat(result.status()).isEqualTo("RESOLVED");
        assertThat(result.replayCount()).isEqualTo(1);
        assertThat(result.error()).isNull();
        assertThat(deviceDataCount(deviceId)).isEqualTo(1);

        DeadLetterResponse resolved = deadLetterService.getDeadLetter(id);
        assertThat(resolved.status()).isEqualTo("RESOLVED");
        assertThat(resolved.resolvedAt()).isNotNull();
        assertThat(resolved.replayable()).isFalse();

        assertThatThrownBy(() -> deadLetterService.replay(id))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("PENDING");
        assertThat(deviceDataCount(deviceId)).isEqualTo(1);
    }

    @Test
    void replayFailureDoesNotCreateNewDeadLetterRow() {
        String deviceId = newDeviceId();
        // metric_value 在 device_data 中为 NOT NULL，空值必然入库失败
        long id = writeDeadLetter(deviceId, "p1", null, eventTime(), 3, DeadLetterErrorType.DATA);
        long before = deadLetterCount(deviceId);

        DeadLetterReplayResponse result = deadLetterService.replay(id);
        assertThat(result.success()).isFalse();
        assertThat(result.status()).isEqualTo("PENDING");
        assertThat(result.replayCount()).isEqualTo(1);
        assertThat(result.error()).isNotBlank();

        // 关键断言：重放失败既不新增死信行，也不写入业务数据
        assertThat(deadLetterCount(deviceId)).isEqualTo(before);
        assertThat(deviceDataCount(deviceId)).isZero();

        DeadLetterResponse row = deadLetterService.getDeadLetter(id);
        assertThat(row.lastError()).isNotBlank();
        assertThat(row.lastReplayedAt()).isNotNull();
        assertThat(row.replayable()).isTrue();
    }

    @Test
    void replayExhaustionAbandonsAndIsNotReopenedByLaterFailure() {
        originalMaxReplayAttempts = deadLetterProperties.getMaxReplayAttempts();
        deadLetterProperties.setMaxReplayAttempts(2);

        String deviceId = newDeviceId();
        LocalDateTime eventTime = eventTime();
        long id = writeDeadLetter(deviceId, "p1", null, eventTime, 3, DeadLetterErrorType.DATA);

        DeadLetterReplayResponse first = deadLetterService.replay(id);
        assertThat(first.status()).isEqualTo("PENDING");
        DeadLetterReplayResponse second = deadLetterService.replay(id);
        assertThat(second.status()).isEqualTo("ABANDONED");
        assertThat(second.replayCount()).isEqualTo(2);

        assertThatThrownBy(() -> deadLetterService.replay(id))
                .isInstanceOf(ApiException.class);

        // 入库侧后续对同一条数据再次失败：只更新详情，不得复活终态
        writeDeadLetter(deviceId, "p1", null, eventTime, 9, DeadLetterErrorType.DATA);
        DeadLetterResponse row = deadLetterService.getDeadLetter(id);
        assertThat(row.status()).isEqualTo("ABANDONED");
        assertThat(row.replayable()).isFalse();
        assertThat(row.attempts()).isEqualTo(9);
        assertThat(deadLetterCount(deviceId)).isEqualTo(1);
    }

    @Test
    void resolvedRowIsNotReopenedByLaterFailure() {
        String deviceId = newDeviceId();
        LocalDateTime eventTime = eventTime();
        long id = writeDeadLetter(deviceId, "p1", 7.0, eventTime, 3, DeadLetterErrorType.DATA);
        assertThat(deadLetterService.replay(id).success()).isTrue();

        writeDeadLetter(deviceId, "p1", 7.0, eventTime, 4, DeadLetterErrorType.UNKNOWN);
        DeadLetterResponse row = deadLetterService.getDeadLetter(id);
        assertThat(row.status()).isEqualTo("RESOLVED");
        assertThat(row.replayCount()).isEqualTo(1);
        assertThat(deadLetterCount(deviceId)).isEqualTo(1);
    }

    @Test
    void abandonBlocksReplayAndRepeatedAbandon() {
        String deviceId = newDeviceId();
        long id = writeDeadLetter(deviceId, "p1", 5.0, eventTime(), 3, DeadLetterErrorType.DATA);

        DeadLetterResponse abandoned = deadLetterService.abandon(id, "数据已无业务价值");
        assertThat(abandoned.status()).isEqualTo("ABANDONED");
        assertThat(abandoned.replayable()).isFalse();
        assertThat(abandoned.lastError()).isEqualTo("数据已无业务价值");

        assertThatThrownBy(() -> deadLetterService.replay(id)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> deadLetterService.abandon(id, null)).isInstanceOf(ApiException.class);
        assertThat(deviceDataCount(deviceId)).isZero();
    }

    @Test
    void listFiltersByDeviceTypeAndStatusAndValidatesParams() {
        String deviceA = newDeviceId();
        String deviceB = newDeviceId();
        writeDeadLetter(deviceA, "p1", 1.0, eventTime(), 1, DeadLetterErrorType.DATA);
        writeDeadLetter(deviceA, "p2", 2.0, eventTime().plusSeconds(1), 1, DeadLetterErrorType.QUEUE_OVERFLOW);
        writeDeadLetter(deviceB, "p1", 3.0, eventTime().plusSeconds(2), 1, DeadLetterErrorType.DATA);

        assertThat(deadLetterService.listDeadLetters(PageRequest.of(1, 10), deviceA, null, null).total())
                .isEqualTo(2);
        assertThat(deadLetterService.listDeadLetters(PageRequest.of(1, 10), deviceA, "QUEUE_OVERFLOW", null).total())
                .isEqualTo(1);
        assertThat(deadLetterService.listDeadLetters(PageRequest.of(1, 10), deviceA, null, "PENDING").total())
                .isEqualTo(2);
        assertThat(deadLetterService.listDeadLetters(PageRequest.of(1, 10), deviceA, null, "RESOLVED").total())
                .isZero();
        assertThat(deadLetterService.listDeadLetters(PageRequest.of(1, 10), null, "data", null).total())
                .isGreaterThanOrEqualTo(2);

        PageResult<DeadLetterResponse> paged = deadLetterService.listDeadLetters(
                PageRequest.of(1, 1), deviceA, null, null);
        assertThat(paged.total()).isEqualTo(2);
        assertThat(paged.records()).hasSize(1);
        assertThat(paged.size()).isEqualTo(1);

        assertThatThrownBy(() -> deadLetterService.listDeadLetters(PageRequest.of(1, 10), null, null, "BROKEN"))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> deadLetterService.listDeadLetters(PageRequest.of(1, 10), null, "NOPE", null))
                .isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> deadLetterService.getDeadLetter(-1L))
                .isInstanceOf(ApiException.class);
    }

    @Test
    void batchReplayByIdsSkipsTerminalRows() {
        String deviceId = newDeviceId();
        long ok = writeDeadLetter(deviceId, "p1", 1.0, eventTime(), 1, DeadLetterErrorType.DATA);
        long bad = writeDeadLetter(deviceId, "p2", null, eventTime().plusSeconds(1), 1, DeadLetterErrorType.DATA);
        long alreadyResolved = writeDeadLetter(deviceId, "p3", 3.0, eventTime().plusSeconds(2), 1,
                DeadLetterErrorType.DATA);
        assertThat(deadLetterService.replay(alreadyResolved).success()).isTrue();

        DeadLetterBatchReplayResponse response = deadLetterService.replayBatch(
                new DeadLetterBatchReplayRequest(List.of(ok, bad, alreadyResolved), null, null, null));
        assertThat(response.requested()).isEqualTo(3);
        assertThat(response.succeeded()).isEqualTo(1);
        assertThat(response.failed()).isEqualTo(1);
        assertThat(response.abandoned()).isZero();
        assertThat(response.skipped()).isEqualTo(1);
        assertThat(response.results()).hasSize(2);
    }

    @Test
    void batchReplayByFilterRespectsLimit() {
        String deviceId = newDeviceId();
        writeDeadLetter(deviceId, "p1", 1.0, eventTime(), 1, DeadLetterErrorType.DATA);
        writeDeadLetter(deviceId, "p2", 2.0, eventTime().plusSeconds(1), 1, DeadLetterErrorType.DATA);
        writeDeadLetter(deviceId, "p3", 3.0, eventTime().plusSeconds(2), 1, DeadLetterErrorType.DATA);

        DeadLetterBatchReplayResponse response = deadLetterService.replayBatch(
                new DeadLetterBatchReplayRequest(null, deviceId, null, 2));
        assertThat(response.requested()).isEqualTo(2);
        assertThat(response.succeeded()).isEqualTo(2);
        assertThat(deadLetterService.listDeadLetters(PageRequest.of(1, 10), deviceId, null, "PENDING").total())
                .isEqualTo(1);
    }

    @Test
    void restEndpointsEnforcePermissions() throws Exception {
        String adminToken = login("admin", "admin123");
        String deviceId = newDeviceId();
        long id = writeDeadLetter(deviceId, "p1", 9.0, eventTime(), 3, DeadLetterErrorType.DATA);
        long toAbandon = writeDeadLetter(deviceId, "p2", 8.0, eventTime().plusSeconds(1), 3,
                DeadLetterErrorType.DATA);

        mockMvc.perform(get("/api/dead-letters")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/dead-letters/{id}/replay", id)).andExpect(status().isUnauthorized());

        String operatorToken = createOperator();
        mockMvc.perform(get("/api/dead-letters").header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/dead-letters/{id}/replay", id)
                        .header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isForbidden());

        MvcResult listed = mockMvc.perform(get("/api/dead-letters")
                        .param("deviceId", deviceId)
                        .param("status", "PENDING")
                        .param("page", "1").param("size", "10")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(body(listed).get("total").asInt()).isEqualTo(2);

        MvcResult replayed = mockMvc.perform(post("/api/dead-letters/{id}/replay", id)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isAccepted())
                .andReturn();
        assertThat(body(replayed).get("success").asBoolean()).isTrue();
        assertThat(body(replayed).get("status").asText()).isEqualTo("RESOLVED");

        MvcResult abandoned = mockMvc.perform(post("/api/dead-letters/{id}/abandon", toAbandon)
                        .param("reason", "人工确认丢弃")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn();
        assertThat(body(abandoned).get("status").asText()).isEqualTo("ABANDONED");

        mockMvc.perform(post("/api/dead-letters/replay")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("deviceId", deviceId))))
                .andExpect(status().isAccepted());

        mockMvc.perform(post("/api/dead-letters/{id}/replay", id)
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isConflict());
    }

    private String createOperator() throws Exception {
        String adminToken = login("admin", "admin123");
        String username = "dl-op-" + shortId();
        MvcResult created = mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username, "password", "Oper1234", "nickname", "死信测试账号"))))
                .andExpect(status().isCreated())
                .andReturn();
        long userId = body(created).get("id").asLong();
        createdUserIds.add(userId);
        Long operatorRoleId = jdbcTemplate.queryForObject(
                "SELECT id FROM sys_role WHERE role_key = 'operator'", Long.class);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/users/{userId}/roles", userId)
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("roleIds", List.of(operatorRoleId)))))
                .andExpect(status().isNoContent());
        return login(username, "Oper1234");
    }

    private String newDeviceId() {
        String deviceId = "dl-" + shortId();
        deviceIds.add(deviceId);
        return deviceId;
    }

    private String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private LocalDateTime eventTime() {
        return LocalDateTime.of(2026, 12, 22, 10, 0, 0);
    }

    private long writeDeadLetter(String deviceId, String pointKey, Double value, LocalDateTime eventTime,
                                 int attempts, DeadLetterErrorType errorType) {
        deadLetterStore.write(new DeadLetterRecord(deviceId, pointKey, value, eventTime,
                eventTime.plusSeconds(1), OffsetDateTime.now(), errorType, "模拟入库失败", attempts));
        DeviceDataDeadLetter row = deadLetterMapper.selectOne(new LambdaQueryWrapper<DeviceDataDeadLetter>()
                .eq(DeviceDataDeadLetter::getDeviceId, deviceId)
                .eq(DeviceDataDeadLetter::getPointKey, pointKey)
                .eq(DeviceDataDeadLetter::getEventTime, eventTime));
        assertThat(row).isNotNull();
        return row.getId();
    }

    private long deadLetterCount(String deviceId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM device_data_dead_letter WHERE device_id = ?", Long.class, deviceId);
        return count == null ? 0 : count;
    }

    private long deviceDataCount(String deviceId) {
        Long count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM device_data WHERE device_id = ?", Long.class, deviceId);
        return count == null ? 0 : count;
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