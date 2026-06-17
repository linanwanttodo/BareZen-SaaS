package com.barezen.saas.common.web.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.web.method.HandlerMethod;

/**
 * 权限点拦截器测试。
 */
class PermissionInterceptorTest {

    private final PermissionInterceptor enabled = new PermissionInterceptor(true, "");
    private final PermissionInterceptor disabled = new PermissionInterceptor(false, "");
    private final HttpServletResponse response = mock(HttpServletResponse.class);

    @Test
    void grantsWhenHeaderContainsAllRequiredPermissions() throws Exception {
        assertTrue(enabled.preHandle(request("PLATFORM.SYSTEM.READ, TENANT.WRITE"),
                response, handler("writeAction")));
    }

    @Test
    void rejectsWhenPermissionMissing() throws Exception {
        BareZenException exception = assertThrows(BareZenException.class,
                () -> enabled.preHandle(request("TENANT.READ"), response,
                        handler("writeAction")));

        assertEquals(CommonErrorCode.FORBIDDEN, exception.errorCode());
    }

    @Test
    void rejectsWhenHeaderMissing() throws Exception {
        assertThrows(BareZenException.class,
                () -> enabled.preHandle(request(null), response, handler("writeAction")));
    }

    @Test
    void skipsCheckWhenAuthenticationDisabled() throws Exception {
        assertTrue(disabled.preHandle(request(null), response, handler("writeAction")));
    }

    @Test
    void allowsInternalServiceCallWithConfiguredToken() throws Exception {
        PermissionInterceptor guarded = new PermissionInterceptor(true, "internal-secret");
        assertTrue(guarded.preHandle(requestWithToken("internal-secret"),
                response, handler("writeAction")));
    }

    @Test
    void rejectsInternalServiceCallWithWrongToken() throws Exception {
        PermissionInterceptor guarded = new PermissionInterceptor(true, "internal-secret");
        assertThrows(BareZenException.class,
                () -> guarded.preHandle(requestWithToken("wrong"), response,
                        handler("writeAction")));
    }

    @Test
    void skipsHandlersWithoutAnnotation() throws Exception {
        assertTrue(enabled.preHandle(request(null), response, handler("plainAction")));
    }

    @Test
    void rejectsInternalPathHandlerWithoutPermissionPoint() throws Exception {
        BareZenException exception = assertThrows(BareZenException.class,
                () -> enabled.preHandle(internalRequest(), response, handler("plainAction")));

        assertEquals(CommonErrorCode.FORBIDDEN, exception.errorCode());
    }

    @Test
    void allowsInternalPathHandlerMarkedPermittedInternal() throws Exception {
        assertTrue(enabled.preHandle(internalRequest(), response,
                handler("permittedInternalAction")));
    }

    @Test
    void allowsInternalPathHandlerWithClassLevelMarker() throws Exception {
        assertTrue(enabled.preHandle(internalRequest(), response,
                classPermittedHandler()));
    }

    @Test
    void allowsInternalPathHandlerWithInternalToken() throws Exception {
        PermissionInterceptor guarded = new PermissionInterceptor(true, "internal-secret");
        HttpServletRequest request = internalRequest();
        when(request.getHeader(PermissionInterceptor.INTERNAL_TOKEN_HEADER))
                .thenReturn("internal-secret");

        assertTrue(guarded.preHandle(request, response, handler("plainAction")));
    }

    @Test
    void skipsInternalPathCheckWhenAuthenticationDisabled() throws Exception {
        assertTrue(disabled.preHandle(internalRequest(), response, handler("plainAction")));
    }

    @Test
    void lowercaseHeaderValuesAreNormalized() throws Exception {
        assertTrue(enabled.preHandle(request("platform.system.read, tenant.write"),
                response, handler("writeAction")));
    }

    @Test
    void grantsWhenMultiplePermissionsRequired() throws Exception {
        assertTrue(enabled.preHandle(request("TENANT.READ, TENANT.WRITE"),
                response, handler("multiAction")));
    }

    private static HandlerMethod handler(String method) throws Exception {
        return new HandlerMethod(new SampleHandler(),
                SampleHandler.class.getDeclaredMethod(method));
    }

    private static HandlerMethod classPermittedHandler() throws Exception {
        return new HandlerMethod(new ClassPermittedHandler(),
                ClassPermittedHandler.class.getDeclaredMethod("classPermittedAction"));
    }

    private static HttpServletRequest request(String permissionsHeader) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(PermissionInterceptor.PERMISSIONS_HEADER))
                .thenReturn(permissionsHeader);
        return request;
    }

    private static HttpServletRequest requestWithToken(String internalToken) {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getHeader(PermissionInterceptor.INTERNAL_TOKEN_HEADER))
                .thenReturn(internalToken);
        return request;
    }

    private static HttpServletRequest internalRequest() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getServletPath()).thenReturn("/internal-api/v1/tenants");
        when(request.getHeader(PermissionInterceptor.PERMISSIONS_HEADER)).thenReturn(null);
        when(request.getHeader(PermissionInterceptor.INTERNAL_TOKEN_HEADER)).thenReturn(null);
        return request;
    }

    static class SampleHandler {
        @RequiresPermission("TENANT.WRITE")
        public void writeAction() {
        }

        @RequiresPermission({"TENANT.READ", "TENANT.WRITE"})
        public void multiAction() {
        }

        public void plainAction() {
        }

        @PermittedInternal
        public void permittedInternalAction() {
        }
    }

    @PermittedInternal
    static class ClassPermittedHandler {
        public void classPermittedAction() {
        }
    }
}
