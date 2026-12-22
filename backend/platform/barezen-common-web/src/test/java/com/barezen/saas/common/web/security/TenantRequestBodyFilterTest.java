package com.barezen.saas.common.web.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * JSON 请求体缓存与 tenantId 提取：不改变控制器读取到的请求体。
 */
class TenantRequestBodyFilterTest {

    private static final UUID TENANT =
            UUID.fromString("11111111-1111-4111-8111-111111111111");

    private final TenantRequestBodyFilter filter = new TenantRequestBodyFilter();

    @Test
    void extractsBodyTenantAndKeepsBodyReadable() throws Exception {
        MockHttpServletRequest request = jsonRequest(
                "{\"tenantId\":\"" + TENANT + "\",\"currency\":\"CNY\"}");
        Object[] attribute = new Object[1];
        String[] body = new String[1];

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            attribute[0] = req.getAttribute(TenantRequestBodyFilter.BODY_TENANT_ATTRIBUTE);
            body[0] = new String(req.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        });

        assertEquals(TENANT.toString(), attribute[0]);
        assertEquals("{\"tenantId\":\"" + TENANT + "\",\"currency\":\"CNY\"}", body[0]);
    }

    @Test
    void bodyWithoutTenantLeavesAttributeEmpty() throws Exception {
        MockHttpServletRequest request = jsonRequest("{\"currency\":\"CNY\"}");
        Object[] attribute = {Boolean.TRUE};
        String[] body = new String[1];

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            attribute[0] = req.getAttribute(TenantRequestBodyFilter.BODY_TENANT_ATTRIBUTE);
            body[0] = new String(req.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        });

        assertNull(attribute[0]);
        assertEquals("{\"currency\":\"CNY\"}", body[0]);
    }

    @Test
    void malformedJsonDoesNotFailFilter() throws Exception {
        MockHttpServletRequest request = jsonRequest("{not-json");
        HttpServletRequest[] seen = new HttpServletRequest[1];

        filter.doFilter(request, new MockHttpServletResponse(), (req, res) -> {
            seen[0] = (HttpServletRequest) req;
        });

        assertNull(seen[0].getAttribute(TenantRequestBodyFilter.BODY_TENANT_ATTRIBUTE));
    }

    private static MockHttpServletRequest jsonRequest(String body) {
        MockHttpServletRequest request =
                new MockHttpServletRequest("POST", "/internal-api/v1/billing/invoices");
        request.setContentType("application/json");
        request.setContent(body.getBytes(StandardCharsets.UTF_8));
        return request;
    }
}
