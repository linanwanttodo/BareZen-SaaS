package com.barezen.saas.tenant.tenant;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.tenant.member.MemberRole;
import java.security.SecureRandom;
import java.util.HexFormat;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 租户领域规则：slug、成员角色与客户端 ID。
 */
public final class TenantRules {

    private static final Pattern SLUG_PATTERN =
            Pattern.compile("^[a-z0-9](?:[a-z0-9-]{1,38}[a-z0-9])$");
    private static final String ROLE_HINT = "角色只能为 OWNER、ADMIN 或 MEMBER";
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final HexFormat HEX = HexFormat.of();

    private TenantRules() {
    }

    /**
     * slug 必须为 3 到 40 位小写字母、数字或连字符，且首尾不能为连字符。
     */
    public static boolean isValidSlug(String slug) {
        return slug != null && SLUG_PATTERN.matcher(slug).matches();
    }

    /**
     * 只接受 OWNER、ADMIN、MEMBER 三种角色。
     */
    public static MemberRole parseRole(String role) {
        if (role == null || role.isBlank()) {
            throw invalidRole();
        }
        try {
            return MemberRole.valueOf(role.trim());
        } catch (IllegalArgumentException exception) {
            throw invalidRole();
        }
    }

    /**
     * 生成对外公开的应用标识，形如 {@code app_} 加 24 位小写十六进制。
     */
    public static String newClientId() {
        byte[] bytes = new byte[12];
        RANDOM.nextBytes(bytes);
        return "app_" + HEX.formatHex(bytes);
    }

    private static BareZenException invalidRole() {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                "请求参数不合法", Map.of("role", ROLE_HINT));
    }
}