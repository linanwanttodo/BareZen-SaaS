package com.barezen.saas.common.web.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.core.error.BareZenException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.method.HandlerMethod;

/**
 * 租户级授权拦截器单元测试。
 */
class TenantAuthorizationInterceptorTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID OTHER_TENANT =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID USER = UUID.fromString("33333333-3333-4333-8333-333333333333");

    private final HandlerMethod handler = handler();

    private static HandlerMethod handler() {
        try {
            return new HandlerMethod(new Sample(), Sample.class.getMethod("endpoint"));
        } catch (NoSuchMethodException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static TenantAuthorizationInterceptor interceptor(boolean enabled, boolean member) {
        return new TenantAuthorizationInterceptor(enabled,
                (tenantId, userId) -> member && TENANT.equals(tenantId));
    }

    @Test
    void disabledInterceptorAllowsEverything() {
        MockHttpServletRequest request = request("/internal-api/v1/catalog/products", TENANT);
        request.addHeader("X-BareZen-User-Id", USER.toString());
        assertDoesNotThrow(() -> interceptor(false, false)
                .preHandle(request, null, handler));
    }

    @Test
    void adminRoleBypassesMembership() {
        MockHttpServletRequest request = request("/internal-api/v1/catalog/products", OTHER_TENANT);
        request.addHeader("X-BareZen-User-Id", USER.toString());
        request.addHeader("X-BareZen-Roles", "ADMIN");
        assertDoesNotThrow(() -> interceptor(true, false)
                .preHandle(request, null, handler));
    }

    @Test
    void memberCanAccessOwnTenant() {
        MockHttpServletRequest request = request("/internal-api/v1/catalog/products", TENANT);
        request.addHeader("X-BareZen-User-Id", USER.toString());
        assertDoesNotThrow(() -> interceptor(true, true)
                .preHandle(request, null, handler));
    }

    @Test
    void nonMemberIsRejectedAsNotFound() {
        MockHttpServletRequest request = request("/internal-api/v1/catalog/products", OTHER_TENANT);
        request.addHeader("X-BareZen-User-Id", USER.toString());
        BareZenException error = assertThrows(BareZenException.class,
                () -> interceptor(true, true).preHandle(request, null, handler));
        assertTrue("COMMON_NOT_FOUND".equals(error.errorCode().code()));
    }

    @Test
    void nestedServicePathIsEnforced() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
                "/internal-api/v1/billing/tenants/" + OTHER_TENANT + "/stats");
        request.addHeader("X-BareZen-User-Id", USER.toString());
        BareZenException error = assertThrows(BareZenException.class,
                () -> interceptor(true, true).preHandle(request, null, handler));
        assertTrue("COMMON_NOT_FOUND".equals(error.errorCode().code()));
    }

    @Test
    void nestedOwnTenantPathIsAllowed() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
                "/internal-api/v1/payments/tenants/" + TENANT + "/stats");
        request.addHeader("X-BareZen-User-Id", USER.toString());
        assertDoesNotThrow(() -> interceptor(true, true).preHandle(request, null, handler));
    }

    @Test
    void queryAndPathTenantMismatchIsRejected() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
                "/internal-api/v1/billing/tenants/" + OTHER_TENANT + "/stats");
        request.addParameter("tenantId", TENANT.toString());
        request.addHeader("X-BareZen-User-Id", USER.toString());
        BareZenException error = assertThrows(BareZenException.class,
                () -> interceptor(true, true).preHandle(request, null, handler));
        assertTrue("COMMON_INVALID_ARGUMENT".equals(error.errorCode().code()));
    }

    @Test
    void bodyTenantIsEnforced() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST",
                "/internal-api/v1/billing/invoices");
        request.setAttribute(TenantRequestBodyFilter.BODY_TENANT_ATTRIBUTE,
                OTHER_TENANT.toString());
        request.addHeader("X-BareZen-User-Id", USER.toString());
        BareZenException error = assertThrows(BareZenException.class,
                () -> interceptor(true, true).preHandle(request, null, handler));
        assertTrue("COMMON_NOT_FOUND".equals(error.errorCode().code()));
    }

    @Test
    void bodyTenantOnOwnTenantIsAllowed() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST",
                "/internal-api/v1/billing/invoices");
        request.setAttribute(TenantRequestBodyFilter.BODY_TENANT_ATTRIBUTE, TENANT.toString());
        request.addHeader("X-BareZen-User-Id", USER.toString());
        assertDoesNotThrow(() -> interceptor(true, true)
                .preHandle(request, null, handler));
    }

    @Test
    void bodyAndQueryTenantMismatchIsRejected() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST",
                "/internal-api/v1/billing/invoices");
        request.addParameter("tenantId", TENANT.toString());
        request.setAttribute(TenantRequestBodyFilter.BODY_TENANT_ATTRIBUTE,
                OTHER_TENANT.toString());
        request.addHeader("X-BareZen-User-Id", USER.toString());
        BareZenException error = assertThrows(BareZenException.class,
                () -> interceptor(true, true).preHandle(request, null, handler));
        assertTrue("COMMON_INVALID_ARGUMENT".equals(error.errorCode().code()));
    }

    @Test
    void malformedBodyTenantIsRejected() {
        MockHttpServletRequest request = new MockHttpServletRequest("POST",
                "/internal-api/v1/billing/invoices");
        request.setAttribute(TenantRequestBodyFilter.BODY_TENANT_ATTRIBUTE, "not-a-uuid");
        request.addHeader("X-BareZen-User-Id", USER.toString());
        BareZenException error = assertThrows(BareZenException.class,
                () -> interceptor(true, true).preHandle(request, null, handler));
        assertTrue("COMMON_INVALID_ARGUMENT".equals(error.errorCode().code()));
    }

    @Test
    void requestWithoutTenantScopeIsAllowed() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
                "/internal-api/v1/catalog/products");
        request.addHeader("X-BareZen-User-Id", USER.toString());
        assertDoesNotThrow(() -> interceptor(true, false)
                .preHandle(request, null, handler));
    }

    @Test
    void tenantPathVariableIsChecked() {
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
                "/internal-api/v1/tenants/" + OTHER_TENANT + "/applications");
        request.addHeader("X-BareZen-User-Id", USER.toString());
        assertThrows(BareZenException.class,
                () -> interceptor(true, true).preHandle(request, null, handler));
    }

    private static MockHttpServletRequest request(String path, UUID tenantId) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.setParameter("tenantId", tenantId.toString());
        return request;
    }

    static class Sample {

        public void endpoint() {
        }
    }
}