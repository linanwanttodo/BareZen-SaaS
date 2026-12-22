package com.barezen.saas.common.web.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ReadListener;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 缓存 JSON 请求体并提取顶层 tenantId。
 *
 * <p>租户授权拦截器只能看到查询参数和路径变量；多数创建接口把 tenantId
 * 放在 JSON 请求体。这里一次性读取 JSON 请求体并包装为可重复读取，
 * 把顶层 tenantId 写入请求属性供拦截器校验，同时不影响控制器读取请求体。</p>
 */
public class TenantRequestBodyFilter extends OncePerRequestFilter {

    public static final String BODY_TENANT_ATTRIBUTE = "barezen.request.body.tenantId";

    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {
        String contentType = request.getContentType();
        if (contentType == null || !contentType.toLowerCase()
                .contains("application/json")) {
            filterChain.doFilter(request, response);
            return;
        }
        byte[] body = request.getInputStream().readAllBytes();
        String tenantId = extractTenantId(body);
        if (tenantId != null) {
            request.setAttribute(BODY_TENANT_ATTRIBUTE, tenantId);
        }
        filterChain.doFilter(new CachedBodyRequest(request, body), response);
    }

    private static String extractTenantId(byte[] body) {
        if (body.length == 0) {
            return null;
        }
        try {
            JsonNode root = JSON.readTree(body);
            if (root == null || !root.isObject()) {
                return null;
            }
            JsonNode tenant = root.path("tenantId");
            if (tenant != null && tenant.isString()) {
                String value = tenant.asText();
                return value == null || value.isBlank() ? null : value;
            }
        } catch (RuntimeException ignored) {
            // 非法 JSON 由控制器参数校验返回 400，这里不重复报错
        }
        return null;
    }

    private static final class CachedBodyRequest extends HttpServletRequestWrapper {

        private final byte[] body;

        CachedBodyRequest(HttpServletRequest request, byte[] body) {
            super(request);
            this.body = body;
        }

        @Override
        public ServletInputStream getInputStream() {
            ByteArrayInputStream input = new ByteArrayInputStream(body);
            return new ServletInputStream() {
                @Override
                public int read() {
                    return input.read();
                }

                @Override
                public int read(byte[] buffer, int offset, int length) {
                    return input.read(buffer, offset, length);
                }

                @Override
                public boolean isFinished() {
                    return input.available() == 0;
                }

                @Override
                public boolean isReady() {
                    return true;
                }

                @Override
                public void setReadListener(ReadListener listener) {
                    throw new UnsupportedOperationException("不支持异步读取");
                }
            };
        }

        @Override
        public BufferedReader getReader() {
            String encoding = getCharacterEncoding();
            Charset charset = encoding == null
                    ? StandardCharsets.UTF_8 : Charset.forName(encoding);
            return new BufferedReader(new InputStreamReader(getInputStream(), charset));
        }

        @Override
        public int getContentLength() {
            return body.length;
        }

        @Override
        public long getContentLengthLong() {
            return body.length;
        }
    }
}
