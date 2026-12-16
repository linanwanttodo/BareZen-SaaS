package com.barezen.saas.common.web.security;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.core.error.BareZenException;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 资源归属校验：非成员 404，管理员与内部调用放行。
 */
class ResourceTenantGuardTest {

    private static final UUID TENANT = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID OTHER = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID USER = UUID.fromString("33333333-3333-4333-8333-333333333333");

    @AfterEach
    void clear() {
        RequestContextHolder.resetRequestAttributes();
    }

    private static void bind(String userId, String roles) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET",
                "/internal-api/v1/billing/invoices/x");
        if (userId != null) {
            request.addHeader("X-BareZen-User-Id", userId);
        }
        if (roles != null) {
            request.addHeader("X-BareZen-Roles", roles);
        }
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
    }

    @Test
    void nonMemberOfResourceTenantIsRejectedAsNotFound() {
        bind(USER.toString(), null);
        ResourceTenantGuard guard = new ResourceTenantGuard((tenantId, userId) -> false);
        BareZenException error = assertThrows(BareZenException.class,
                () -> guard.requireAccess(OTHER));
        assertTrue("COMMON_NOT_FOUND".equals(error.errorCode().code()));
    }

    @Test
    void memberCanAccessOwnResource() {
        bind(USER.toString(), null);
        ResourceTenantGuard guard = new ResourceTenantGuard((tenantId, userId) ->
                TENANT.equals(tenantId));
        assertDoesNotThrow(() -> guard.requireAccess(TENANT));
    }

    @Test
    void adminBypassesMembership() {
        bind(USER.toString(), "PLATFORM_ADMIN");
        ResourceTenantGuard guard = new ResourceTenantGuard((tenantId, userId) -> false);
        assertDoesNotThrow(() -> guard.requireAccess(OTHER));
    }

    @Test
    void internalCallWithoutUserHeaderIsAllowed() {
        bind(null, null);
        ResourceTenantGuard guard = new ResourceTenantGuard((tenantId, userId) -> false);
        assertDoesNotThrow(() -> guard.requireAccess(OTHER));
    }

    @Test
    void missingRequestContextIsAllowed() {
        ResourceTenantGuard guard = new ResourceTenantGuard((tenantId, userId) -> false);
        assertDoesNotThrow(() -> guard.requireAccess(OTHER));
    }
}
