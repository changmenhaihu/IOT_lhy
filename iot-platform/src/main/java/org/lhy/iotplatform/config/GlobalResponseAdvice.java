package org.lhy.iotplatform.config;

import org.lhy.iotplatform.dto.ApiError;
import org.lhy.iotplatform.dto.ApiResponse;
import org.springframework.core.MethodParameter;
import org.springframework.http.MediaType;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;

/**
 * 统一成功响应包裹：将控制器返回的正常结果包裹为 {@code ApiResponse{code=0,message,data,timestamp}}。
 * <p>
 * 不包裹的场景（保持原样，避免破坏既有消费方）：
 * <ul>
 *     <li>{@link ApiError} / {@link ApiResponse} —— 错误体已是统一格式，ApiResponse 防止二次包裹；</li>
 *     <li>null / void（204 空响应）；</li>
 *     <li>String 返回值 —— StringHttpMessageConverter 无法写出对象；</li>
 *     <li>驱动配置端点 GET /api/collector/config —— 采集器按 CollectorConfigResponse 直接解析；</li>
 *     <li>OpenAPI 文档端点 —— springdoc 需输出原始 OpenAPI JSON。</li>
 * </ul>
 */
@RestControllerAdvice
public class GlobalResponseAdvice implements ResponseBodyAdvice<Object> {

    private static final String COLLECTOR_CONFIG_PATH = "/api/collector/config";

    @Override
    public boolean supports(MethodParameter returnType, Class<? extends HttpMessageConverter<?>> converterType) {
        return true;
    }

    @Override
    public Object beforeBodyWrite(Object body,
                                  MethodParameter returnType,
                                  MediaType selectedContentType,
                                  Class<? extends HttpMessageConverter<?>> selectedConverterType,
                                  ServerHttpRequest request,
                                  ServerHttpResponse response) {
        if (body == null || body instanceof ApiError || body instanceof ApiResponse) {
            return body;
        }
        // String 返回值交给 StringHttpMessageConverter，包裹成对象会导致写出异常
        if (body instanceof String) {
            return body;
        }
        String path = request.getURI().getPath();
        if (isExcludedPath(path)) {
            return body;
        }
        return ApiResponse.ok(body);
    }

    private boolean isExcludedPath(String path) {
        if (path == null) {
            return false;
        }
        if (COLLECTOR_CONFIG_PATH.equals(path)) {
            return true;
        }
        return path.startsWith("/v3/api-docs")
                || path.startsWith("/swagger-ui")
                || path.startsWith("/webjars");
    }
}
