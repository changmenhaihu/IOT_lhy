package org.lhy.iotplatform;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 契约冻结：统一成功响应信封 + 分页结构 + 排除端点契约。
 */
@AutoConfigureMockMvc
class ApiContractTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void successResponsesAreWrappedInApiResponse() throws Exception {
        String token = login("admin", "admin123");

        // 单个对象响应被包裹
        JsonNode device = jsonBody(mockMvc.perform(get("/api/devices/{deviceId}", "sim-01")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn());
        assertEnvelope(device);
        assertThat(device.get("data").get("deviceId").asText()).isEqualTo("sim-01");

        // 列表响应改为分页结构后仍被包裹
        JsonNode devices = jsonBody(mockMvc.perform(get("/api/devices")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn());
        assertEnvelope(devices);
        JsonNode page = devices.get("data");
        assertThat(page.has("records")).isTrue();
        assertThat(page.has("total")).isTrue();
        assertThat(page.get("page").asLong()).isEqualTo(1);
        assertThat(page.get("size").asLong()).isEqualTo(20);
    }

    @Test
    void errorResponseUsesApiErrorAndIsNotWrappedAgain() throws Exception {
        JsonNode error = jsonBody(mockMvc.perform(get("/api/devices/{deviceId}", "not-exist")
                        .header("Authorization", "Bearer " + login("admin", "admin123")))
                .andExpect(status().isNotFound())
                .andReturn());
        // ApiError 直接作为根对象：含 message/path/status，无 data 字段（不被二次包裹）
        assertThat(error.has("data")).isFalse();
        assertThat(error.get("status").asInt()).isEqualTo(404);
        assertThat(error.get("message").asText()).isNotBlank();
        assertThat(error.get("path").asText()).isEqualTo("/api/devices/not-exist");
    }

    @Test
    void collectorConfigAndOpenApiDocsStayUnwrapped() throws Exception {
        // 驱动配置端点必须保持原结构，供采集器直接解析
        JsonNode config = jsonBody(mockMvc.perform(get("/api/collector/config"))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(config.has("version")).isTrue();
        assertThat(config.has("devices")).isTrue();
        assertThat(config.has("data")).isFalse();
        assertThat(config.has("code")).isFalse();

        // OpenAPI 文档端点保持原始 JSON
        JsonNode docs = jsonBody(mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn());
        assertThat(docs.has("openapi")).isTrue();
        assertThat(docs.has("data")).isFalse();
    }

    private void assertEnvelope(JsonNode node) {
        assertThat(node.get("code").asInt()).isEqualTo(0);
        assertThat(node.get("message").asText()).isEqualTo("ok");
        assertThat(node.has("data")).isTrue();
        assertThat(node.has("timestamp")).isTrue();
    }

    private JsonNode jsonBody(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    private String login(String username, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username, "password", password))))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode envelope = jsonBody(result);
        return envelope.get("data").get("token").asText();
    }
}
