package org.lhy.iotplatform.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@AutoConfigureMockMvc
class SecurityIntegrationTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void collectorConfigIsWhitelistedWhileDevicesRequireToken() throws Exception {
        mockMvc.perform(get("/api/collector/config"))
                .andExpect(status().isOk());

        MvcResult missingToken = mockMvc.perform(get("/api/devices"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andReturn();
        JsonNode error = body(missingToken);
        assertThat(error.get("status").asInt()).isEqualTo(401);
        assertThat(error.get("error").asText()).isEqualTo("Unauthorized");
        assertThat(error.get("message").asText()).isEqualTo("未登录或缺少 Authorization 请求头");
        assertThat(error.get("path").asText()).isEqualTo("/api/devices");
        assertThat(error.get("timestamp").asText()).isNotBlank();

        MvcResult badToken = mockMvc.perform(get("/api/devices")
                        .header("Authorization", "Bearer not-a-real-token"))
                .andExpect(status().isUnauthorized())
                .andReturn();
        assertThat(body(badToken).get("message").asText()).isEqualTo("登录已失效，请重新登录");
    }

    @Test
    void loginMeAndLogoutFlow() throws Exception {
        MvcResult wrongPassword = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", "admin", "password", "wrong-password"))))
                .andExpect(status().isUnauthorized())
                .andReturn();
        assertThat(body(wrongPassword).get("message").asText()).isEqualTo("用户名或密码错误");

        String token = login("admin", "admin123");
        JsonNode me = body(mockMvc.perform(get("/api/auth/me")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(me.get("username").asText()).isEqualTo("admin");
        List<String> perms = textList(me.get("permList"));
        assertThat(perms).contains("device:view", "device:delete", "log:view", "user:view", "role:view", "perm:view");

        mockMvc.perform(get("/api/devices").header("Authorization", token))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/auth/logout").header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void operatorCanViewButCannotMutate() throws Exception {
        String adminToken = login("admin", "admin123");
        String username = "sec-op-" + shortId();
        long userId = createUser(adminToken, username, "Oper1234");
        long operatorRoleId = findRoleId(adminToken, "operator");
        String operatorToken = null;
        try {
            mockMvc.perform(put("/api/users/{userId}/roles", userId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("roleIds", List.of(operatorRoleId)))))
                    .andExpect(status().isNoContent());

            operatorToken = login(username, "Oper1234");
            mockMvc.perform(get("/api/devices").header("Authorization", "Bearer " + operatorToken))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/api/devices/sim-01").header("Authorization", "Bearer " + operatorToken))
                    .andExpect(status().isOk());
            mockMvc.perform(get("/api/devices/sim-01/tasks").header("Authorization", "Bearer " + operatorToken))
                    .andExpect(status().isOk());

            JsonNode me = body(mockMvc.perform(get("/api/auth/me")
                            .header("Authorization", "Bearer " + operatorToken))
                    .andExpect(status().isOk())
                    .andReturn());
            List<String> perms = textList(me.get("permList"));
            assertThat(perms).containsExactlyInAnyOrder(
                    "device:view", "point:view", "task:view", "data:view", "control:execute", "command:query");

            // command:query 已拆分：operator 可查询指令（不存在的指令返回 404 而非 403）
            mockMvc.perform(get("/api/commands/{commandId}", UUID.randomUUID().toString())
                            .header("Authorization", "Bearer " + operatorToken))
                    .andExpect(status().isNotFound());

            MvcResult forbiddenDelete = mockMvc.perform(delete("/api/devices/sim-01")
                            .header("Authorization", "Bearer " + operatorToken))
                    .andExpect(status().isForbidden())
                    .andReturn();
            JsonNode forbidden = body(forbiddenDelete);
            assertThat(forbidden.get("status").asInt()).isEqualTo(403);
            assertThat(forbidden.get("error").asText()).isEqualTo("Forbidden");
            assertThat(forbidden.get("message").asText()).isEqualTo("权限不足，禁止访问");
            assertThat(forbidden.get("path").asText()).isEqualTo("/api/devices/sim-01");

            mockMvc.perform(post("/api/devices")
                            .header("Authorization", "Bearer " + operatorToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(devicePayload("op-forbidden-" + shortId()))))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get("/api/audit/logs").header("Authorization", "Bearer " + operatorToken))
                    .andExpect(status().isForbidden());

            Integer simStillExists = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM device WHERE device_id = 'sim-01'", Integer.class);
            assertThat(simStillExists).isEqualTo(1);
        } finally {
            mockMvc.perform(delete("/api/users/{userId}", userId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());
        }
        mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + operatorToken))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void changePasswordInvalidatesOldTokens() throws Exception {
        String adminToken = login("admin", "admin123");
        String username = "sec-chg-" + shortId();
        long userId = createUser(adminToken, username, "Init1234");
        String userToken = login(username, "Init1234");
        try {
            mockMvc.perform(post("/api/auth/changePassword")
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "oldPassword", "Init1234",
                                    "newPassword", "New12345",
                                    "confirmPassword", "Mismatch123"))))
                    .andExpect(status().isBadRequest());

            mockMvc.perform(post("/api/auth/changePassword")
                            .header("Authorization", "Bearer " + userToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "oldPassword", "Init1234",
                                    "newPassword", "New12345",
                                    "confirmPassword", "New12345"))))
                    .andExpect(status().isNoContent());

            mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + userToken))
                    .andExpect(status().isUnauthorized());
            mockMvc.perform(post("/api/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("username", username, "password", "Init1234"))))
                    .andExpect(status().isUnauthorized());

            String newToken = login(username, "New12345");
            mockMvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + newToken))
                    .andExpect(status().isOk());
        } finally {
            mockMvc.perform(delete("/api/users/{userId}", userId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());
        }
    }

    @Test
    void auditLogRecordsSuccessAndFailureAsynchronously() throws Exception {
        String adminToken = login("admin", "admin123");
        String deviceId = "audit-" + shortId();
        Map<String, Object> payload = devicePayload(deviceId);
        try {
            mockMvc.perform(post("/api/devices")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(payload)))
                    .andExpect(status().isCreated());
            mockMvc.perform(post("/api/devices")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(payload)))
                    .andExpect(status().isConflict());

            awaitCountAtLeast(1,
                    "SELECT COUNT(*) FROM sys_operate_log WHERE module = '设备管理' AND action = '创建设备' "
                            + "AND is_success = 1 AND request_params LIKE ?",
                    "%" + deviceId + "%");
            awaitCountAtLeast(1,
                    "SELECT COUNT(*) FROM sys_operate_log WHERE module = '设备管理' AND action = '创建设备' "
                            + "AND is_success = 0 AND error_msg IS NOT NULL AND request_params LIKE ?",
                    "%" + deviceId + "%");

            JsonNode failurePage = body(mockMvc.perform(get("/api/audit/logs")
                            .param("module", "设备管理")
                            .param("isSuccess", "0")
                            .param("page", "1")
                            .param("size", "5")
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andReturn());
            assertThat(failurePage.get("page").asLong()).isEqualTo(1);
            assertThat(failurePage.get("size").asLong()).isEqualTo(5);
            assertThat(failurePage.get("total").asLong()).isGreaterThanOrEqualTo(1);
            JsonNode failureRecord = failurePage.get("records").get(0);
            assertThat(failureRecord.get("userName").asText()).isEqualTo("admin");
            assertThat(failureRecord.get("module").asText()).isEqualTo("设备管理");
            assertThat(failureRecord.get("action").asText()).isEqualTo("创建设备");
            assertThat(failureRecord.get("requestUrl").asText()).isEqualTo("/api/devices");
            assertThat(failureRecord.get("requestMethod").asText()).isEqualTo("POST");
            assertThat(failureRecord.get("isSuccess").asInt()).isEqualTo(0);
            assertThat(failureRecord.get("errorMsg").asText()).contains("已存在");
            assertThat(failureRecord.get("requestParams").asText()).contains(deviceId);
            assertThat(failureRecord.get("logId").asText()).isNotBlank();
            assertThat(failureRecord.get("costTime").asLong()).isGreaterThanOrEqualTo(0);

            JsonNode successPage = body(mockMvc.perform(get("/api/audit/logs")
                            .param("module", "设备管理")
                            .param("isSuccess", "1")
                            .param("userId", failureRecord.get("userId").asText())
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isOk())
                    .andReturn());
            JsonNode successRecord = successPage.get("records").get(0);
            assertThat(successRecord.get("action").asText()).isEqualTo("创建设备");
            assertThat(successRecord.get("responseResult").asText()).contains(deviceId);
        } finally {
            mockMvc.perform(delete("/api/devices/{deviceId}", deviceId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());
        }
    }

    @Test
    void rbacAdminCrudAndCacheInvalidation() throws Exception {
        String adminToken = login("admin", "admin123");
        String suffix = shortId();

        long permId = -1;
        long roleId = -1;
        long userId = -1;
        try {
            // 新建权限
            JsonNode perm = body(mockMvc.perform(post("/api/permissions")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "permKey", "demo:run:" + suffix,
                                    "permName", "演示权限",
                                    "status", 1))))
                    .andExpect(status().isCreated())
                    .andReturn());
            permId = perm.get("id").asLong();
            assertThat(perm.get("permKey").asText()).isEqualTo("demo:run:" + suffix);

            // 新建角色并绑定该权限
            JsonNode role = body(mockMvc.perform(post("/api/roles")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("roleName", "演示角色-" + suffix, "roleKey", "demo-" + suffix))))
                    .andExpect(status().isCreated())
                    .andReturn());
            roleId = role.get("id").asLong();
            mockMvc.perform(put("/api/roles/{roleId}/permissions", roleId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("permIds", List.of(permId)))))
                    .andExpect(status().isNoContent());

            // 新建用户并分配该角色，首次登录后权限进入缓存
            String username = "sec-rbac-" + suffix;
            userId = createUser(adminToken, username, "Rbac1234");
            mockMvc.perform(put("/api/users/{userId}/roles", userId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("roleIds", List.of(roleId)))))
                    .andExpect(status().isNoContent());
            String userToken = login(username, "Rbac1234");
            JsonNode me = body(mockMvc.perform(get("/api/auth/me")
                            .header("Authorization", "Bearer " + userToken))
                    .andExpect(status().isOk())
                    .andReturn());
            assertThat(textList(me.get("permList"))).containsExactly("demo:run:" + suffix);

            // 修改角色绑定的权限后，用户再次 /me 能看到新权限（权限缓存已失效）
            long deviceViewPermId = findPermissionId(adminToken, "device:view");
            mockMvc.perform(put("/api/roles/{roleId}/permissions", roleId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("permIds", List.of(deviceViewPermId)))))
                    .andExpect(status().isNoContent());
            JsonNode refreshed = body(mockMvc.perform(get("/api/auth/me")
                            .header("Authorization", "Bearer " + userToken))
                    .andExpect(status().isOk())
                    .andReturn());
            assertThat(textList(refreshed.get("permList"))).containsExactly("device:view");

            // 内置 admin 角色不可删除
            long adminRoleId = findRoleId(adminToken, "admin");
            mockMvc.perform(delete("/api/roles/{roleId}", adminRoleId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isBadRequest());

            // 删除已绑定给角色的权限后，角色关联清理，用户权限缓存失效
            JsonNode extraPerm = body(mockMvc.perform(post("/api/permissions")
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of(
                                    "permKey", "demo:del:" + suffix,
                                    "permName", "待删除权限",
                                    "status", 1))))
                    .andExpect(status().isCreated())
                    .andReturn());
            long extraPermId = extraPerm.get("id").asLong();
            mockMvc.perform(put("/api/roles/{roleId}/permissions", roleId)
                            .header("Authorization", "Bearer " + adminToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(Map.of("permIds", List.of(extraPermId)))))
                    .andExpect(status().isNoContent());
            JsonNode withExtra = body(mockMvc.perform(get("/api/auth/me")
                            .header("Authorization", "Bearer " + userToken))
                    .andExpect(status().isOk())
                    .andReturn());
            assertThat(textList(withExtra.get("permList"))).containsExactly("demo:del:" + suffix);

            mockMvc.perform(delete("/api/permissions/{permId}", extraPermId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());
            JsonNode afterPermDelete = body(mockMvc.perform(get("/api/auth/me")
                            .header("Authorization", "Bearer " + userToken))
                    .andExpect(status().isOk())
                    .andReturn());
            assertThat(textList(afterPermDelete.get("permList"))).isEmpty();

            // 清理未被角色引用的原始演示权限
            mockMvc.perform(delete("/api/permissions/{permId}", permId)
                            .header("Authorization", "Bearer " + adminToken))
                    .andExpect(status().isNoContent());
            permId = -1;
        } finally {
            if (userId > 0) {
                mockMvc.perform(delete("/api/users/{userId}", userId)
                                .header("Authorization", "Bearer " + adminToken))
                        .andExpect(status().isNoContent());
            }
            if (roleId > 0) {
                mockMvc.perform(delete("/api/roles/{roleId}", roleId)
                                .header("Authorization", "Bearer " + adminToken))
                        .andExpect(status().isNoContent());
            }
            if (permId > 0) {
                mockMvc.perform(delete("/api/permissions/{permId}", permId)
                                .header("Authorization", "Bearer " + adminToken))
                        .andExpect(status().isNoContent());
            }
        }
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode response = body(result);
        assertThat(response.get("tokenType").asText()).isEqualTo("Bearer");
        assertThat(response.get("expiresInSeconds").asLong()).isPositive();
        return response.get("token").asText();
    }

    private long createUser(String adminToken, String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/users")
                        .header("Authorization", "Bearer " + adminToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json(Map.of("username", username, "password", password, "nickname", "测试用户"))))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode created = body(result);
        assertThat(created.get("roleIds").isArray()).isTrue();
        assertThat(created.has("password")).isFalse();
        return created.get("id").asLong();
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

    private long findPermissionId(String adminToken, String permKey) throws Exception {
        JsonNode permissions = body(mockMvc.perform(get("/api/permissions")
                        .header("Authorization", "Bearer " + adminToken))
                .andExpect(status().isOk())
                .andReturn()).get("records");
        for (JsonNode permission : permissions) {
            if (permKey.equals(permission.get("permKey").asText())) {
                return permission.get("id").asLong();
            }
        }
        throw new AssertionError("未找到权限: " + permKey);
    }

    private void awaitCountAtLeast(int expected, String sql, Object... args) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5000;
        int count = 0;
        while (System.currentTimeMillis() < deadline) {
            Integer value = jdbcTemplate.queryForObject(sql, Integer.class, args);
            count = value == null ? 0 : value;
            if (count >= expected) {
                return;
            }
            Thread.sleep(100);
        }
        assertThat(count).as("期望异步审计日志落库，SQL=%s", sql).isGreaterThanOrEqualTo(expected);
    }

    private Map<String, Object> devicePayload(String deviceId) {
        return Map.of(
                "deviceId", deviceId,
                "deviceName", "审计测试设备",
                "host", "127.0.0.1");
    }

    private String json(Object value) throws Exception {
        return objectMapper.writeValueAsString(value);
    }

    private JsonNode body(MvcResult result) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
        // 统一成功响应信封 {code,message,data,timestamp}：解包 data 供断言使用；错误体 ApiError 原样返回
        if (root.isObject() && root.path("code").asInt(-1) == 0 && root.has("data")) {
            return root.get("data");
        }
        return root;
    }

    private List<String> textList(JsonNode arrayNode) {
        List<String> values = new ArrayList<>();
        if (arrayNode != null && arrayNode.isArray()) {
            arrayNode.forEach(node -> values.add(node.asText()));
        }
        return values;
    }

    private String shortId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
