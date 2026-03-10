package com.barezen.saas.tenant.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.tenant.member.MemberRole;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 租户领域规则单元测试。
 */
class TenantRulesTest {

    @Test
    void acceptsValidSlugs() {
        assertTrue(TenantRules.isValidSlug("demo"));
        assertTrue(TenantRules.isValidSlug("acme-1"));
        assertTrue(TenantRules.isValidSlug("a-b"));
        assertTrue(TenantRules.isValidSlug("a".repeat(40)));
    }

    @Test
    void rejectsInvalidSlugs() {
        assertFalse(TenantRules.isValidSlug(null));
        assertFalse(TenantRules.isValidSlug(""));
        assertFalse(TenantRules.isValidSlug("ab"));
        assertFalse(TenantRules.isValidSlug("-abc"));
        assertFalse(TenantRules.isValidSlug("abc-"));
        assertFalse(TenantRules.isValidSlug("ABC"));
        assertFalse(TenantRules.isValidSlug("a_b"));
        assertFalse(TenantRules.isValidSlug("a b"));
        assertFalse(TenantRules.isValidSlug("a".repeat(41)));
    }

    @Test
    void parsesAllowedRoles() {
        assertEquals(MemberRole.OWNER, TenantRules.parseRole("OWNER"));
        assertEquals(MemberRole.ADMIN, TenantRules.parseRole("ADMIN"));
        assertEquals(MemberRole.MEMBER, TenantRules.parseRole("MEMBER"));
    }

    @Test
    void rejectsUnknownRoles() {
        for (String role : new String[] {null, "", "owner", "SUPERADMIN"}) {
            BareZenException exception = assertThrows(BareZenException.class,
                    () -> TenantRules.parseRole(role));
            assertEquals(CommonErrorCode.INVALID_ARGUMENT, exception.errorCode());
            assertTrue(exception.details().containsKey("role"));
        }
    }

    @Test
    void generatesSafeUniqueClientIds() {
        Set<String> clientIds = new HashSet<>();
        for (int index = 0; index < 200; index++) {
            String clientId = TenantRules.newClientId();
            assertTrue(clientId.matches("^app_[0-9a-f]{24}$"), "clientId 格式不正确: " + clientId);
            clientIds.add(clientId);
        }
        assertEquals(200, clientIds.size());
    }
}