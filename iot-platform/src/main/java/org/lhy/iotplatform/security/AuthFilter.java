package org.lhy.iotplatform.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.Filter;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.ServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.lhy.iotplatform.config.WebSocketProperties;
import org.lhy.iotplatform.dto.ApiError;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class AuthFilter implements Filter {

    private static final String LOGIN_PATH = "/api/auth/login";
    private static final String COLLECTOR_CONFIG_PATH = "/api/collector/config";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String[] DOC_PATH_PREFIXES = {
            "/v3/api-docs",
            "/swagger-ui",
            "/swagger-ui.html",
            "/webjars/swagger-ui"
    };

    private final TokenService tokenService;
    private final ObjectMapper objectMapper;
    private final WebSocketProperties webSocketProperties;

    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (!(request instanceof HttpServletRequest httpRequest)
                || !(response instanceof HttpServletResponse httpResponse)) {
            chain.doFilter(request, response);
            return;
        }
        if (isWhitelisted(httpRequest)) {
            chain.doFilter(request, response);
            return;
        }
        String token = extractToken(httpRequest.getHeader(AUTHORIZATION_HEADER));
        if (token == null || token.isBlank()) {
            writeError(httpResponse, HttpStatus.UNAUTHORIZED, "未登录或缺少 Authorization 请求头",
                    httpRequest.getRequestURI());
            return;
        }
        try {
            TokenData tokenData = tokenService.getTokenData(token);
            if (tokenData == null) {
                writeError(httpResponse, HttpStatus.UNAUTHORIZED, "登录已失效，请重新登录",
                        httpRequest.getRequestURI());
                return;
            }
            List<String> permList = tokenService.getPermKeys(tokenData.getUserId());
            httpRequest.setAttribute(AuthAttributes.USER_ID, tokenData.getUserId());
            httpRequest.setAttribute(AuthAttributes.USERNAME, tokenData.getUsername());
            httpRequest.setAttribute(AuthAttributes.PERM_LIST, permList);
            httpRequest.setAttribute(AuthAttributes.TOKEN, token);
        } catch (DataAccessException e) {
            log.error("认证服务访问 Redis 失败", e);
            writeError(httpResponse, HttpStatus.SERVICE_UNAVAILABLE, "认证服务不可用，请稍后重试",
                    httpRequest.getRequestURI());
            return;
        }
        chain.doFilter(request, response);
    }

    private boolean isWhitelisted(HttpServletRequest request) {
        String path = request.getRequestURI();
        String method = request.getMethod();
        if (LOGIN_PATH.equals(path) && HttpMethod.POST.matches(method)) {
            return true;
        }
        if (COLLECTOR_CONFIG_PATH.equals(path) && HttpMethod.GET.matches(method)) {
            return true;
        }
        // WebSocket 握手是普通 GET，浏览器无法带 Authorization 头；
        // 鉴权由 DashboardHandshakeInterceptor（query token）或首帧 auth 完成，此处放行。
        if (HttpMethod.GET.matches(method) && path.equals(webSocketProperties.getPath())) {
            return true;
        }
        // OpenAPI 文档与 Swagger UI 静态资源：仅 GET 放行，便于查看接口契约
        if (HttpMethod.GET.matches(method)) {
            for (String prefix : DOC_PATH_PREFIXES) {
                if (path.equals(prefix) || path.startsWith(prefix + "/")) {
                    return true;
                }
            }
        }
        return false;
    }

    private String extractToken(String authorization) {
        if (authorization == null) {
            return null;
        }
        String value = authorization.trim();
        if (value.regionMatches(true, 0, BEARER_PREFIX, 0, BEARER_PREFIX.length())) {
            return value.substring(BEARER_PREFIX.length()).trim();
        }
        return value;
    }

    private void writeError(HttpServletResponse response, HttpStatus status, String message, String path)
            throws IOException {
        ApiError body = new ApiError(Instant.now(), status.value(), status.getReasonPhrase(), message, path);
        response.setStatus(status.value());
        response.setContentType("application/json;charset=UTF-8");
        objectMapper.writeValue(response.getWriter(), body);
    }
}
