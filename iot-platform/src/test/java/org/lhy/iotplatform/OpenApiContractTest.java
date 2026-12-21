package org.lhy.iotplatform;

import org.junit.jupiter.api.Test;
import org.lhy.iotplatform.support.AbstractIntegrationTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * OpenAPI 契约测试：文档端点在鉴权白名单内可达，且已扫描控制器与 Bearer 认证方案。
 */
@AutoConfigureMockMvc
class OpenApiContractTest extends AbstractIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void apiDocsArePublicAndDescribeBearerAuth() throws Exception {
        String json = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/json"))
                .andReturn().getResponse().getContentAsString();

        org.assertj.core.api.Assertions.assertThat(json)
                .contains("\"openapi\"")
                .contains("bearerAuth")
                .contains("/api/commands/{commandId}")
                .contains("/api/devices");
    }
}
