package org.lhy.iotplatform.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * OpenAPI 3 文档配置：全局 Bearer Token 认证说明。
 * 接口权限标注（@RequirePerm）由 springdoc 扫描控制器生成，错误响应沿用 ApiError。
 */
@Configuration
public class OpenApiConfig {

    private static final String SECURITY_SCHEME = "bearerAuth";

    @Bean
    public OpenAPI iotOpenAPI() {
        SecurityScheme bearerAuth = new SecurityScheme()
                .type(SecurityScheme.Type.HTTP)
                .scheme("bearer")
                .bearerFormat("UUID")
                .in(SecurityScheme.In.HEADER)
                .name("Authorization")
                .description("登录 POST /api/auth/login 返回的 Token，除白名单接口外均需携带");

        return new OpenAPI()
                .info(new Info()
                        .title("IOT 平台 API")
                        .version("v1")
                        .description("工业物联网平台 REST API：认证与 RBAC、设备/点位/采集任务管理、"
                                + "历史数据查询、远程控制与指令状态、操作审计。白名单接口"
                                + "（POST /api/auth/login、GET /api/collector/config、文档端点）无需 Token。"))
                .components(new Components().addSecuritySchemes(SECURITY_SCHEME, bearerAuth))
                .addSecurityItem(new SecurityRequirement().addList(SECURITY_SCHEME));
    }
}
