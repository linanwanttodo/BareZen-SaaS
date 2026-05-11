package com.barezen.saas.identity.auth;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.identity.config.JwtProperties;
import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 基于 JDK {@link Mac} 与 Jackson 的 HMAC-SHA256 JWT 实现。
 *
 * <p>只签发和校验 HS256 令牌，不引入第三方 JWT 库。校验失败统一抛出
 * {@link CommonErrorCode#UNAUTHORIZED}，不向客户端暴露具体原因。</p>
 */
@Component
public class JwtService {

    private static final String HMAC_ALGORITHM = "HmacSHA256";
    private static final String HEADER_ALGORITHM = "HS256";
    private static final String HEADER_TYPE = "JWT";
    private static final int MIN_SECRET_BYTES = 32;

    private final ObjectMapper objectMapper;
    private final byte[] secret;
    private final String issuer;
    private final String audience;
    private final Duration accessTokenTtl;
    private final Clock clock;

    @Autowired
    public JwtService(JwtProperties properties) {
        this(properties, JsonMapper.builder().build(), Clock.systemUTC());
    }

    public JwtService(JwtProperties properties, ObjectMapper objectMapper, Clock clock) {
        Objects.requireNonNull(properties, "properties");
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper");
        this.clock = Objects.requireNonNull(clock, "clock");
        String configuredSecret = properties.getJwtSecret();
        if (configuredSecret == null || configuredSecret.isBlank()) {
            throw new IllegalStateException("缺少 JWT 签名密钥配置 barezen.identity.jwt-secret");
        }
        this.secret = configuredSecret.getBytes(StandardCharsets.UTF_8);
        if (secret.length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT 签名密钥长度不得少于 32 字节");
        }
        this.issuer = requireText(properties.getIssuer(), "JWT issuer 不能为空");
        this.audience = requireText(properties.getAudience(), "JWT audience 不能为空");
        this.accessTokenTtl = Objects.requireNonNull(properties.getAccessTokenTtl(), "accessTokenTtl");
        if (accessTokenTtl.isZero() || accessTokenTtl.isNegative()) {
            throw new IllegalStateException("JWT 有效期必须大于 0");
        }
    }

    /**
     * 为指定用户签发访问令牌。
     *
     * @param userId      用户 ID
     * @param roles       角色编码
     * @param permissions 权限点编码，来自角色权限关联
     */
    public IssuedToken issue(UUID userId, List<String> roles, List<String> permissions) {
        Objects.requireNonNull(userId, "userId");
        List<String> safeRoles = roles == null ? List.of() : List.copyOf(roles);
        List<String> safePermissions = permissions == null ? List.of()
                : permissions.stream().distinct().sorted().toList();
        Instant issuedAt = clock.instant();
        Instant expiresAt = issuedAt.plus(accessTokenTtl);

        Map<String, Object> header = new LinkedHashMap<>();
        header.put("alg", HEADER_ALGORITHM);
        header.put("typ", HEADER_TYPE);

        Map<String, Object> claims = new LinkedHashMap<>();
        claims.put("sub", userId.toString());
        claims.put("iss", issuer);
        claims.put("aud", audience);
        claims.put("iat", issuedAt.getEpochSecond());
        claims.put("exp", expiresAt.getEpochSecond());
        claims.put("roles", safeRoles);
        claims.put("perms", safePermissions);

        String signingInput = encodeJson(header) + "." + encodeJson(claims);
        String token = signingInput + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(rawSign(signingInput));
        return new IssuedToken(token, accessTokenTtl.toSeconds());
    }

    /**
     * 校验令牌并返回声明。签名错误、结构错误、签发方不符或已过期都视为未认证。
     */
    public JwtClaims parse(String token) {
        if (token == null || token.isBlank()) {
            throw unauthorized();
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3 || parts[0].isEmpty() || parts[1].isEmpty() || parts[2].isEmpty()) {
            throw unauthorized();
        }

        Map<String, Object> header = readJson(parts[0]);
        if (!HEADER_ALGORITHM.equals(header.get("alg"))) {
            throw unauthorized();
        }

        byte[] presentedSignature;
        try {
            presentedSignature = Base64.getUrlDecoder().decode(parts[2]);
        } catch (IllegalArgumentException exception) {
            throw unauthorized();
        }
        byte[] expectedSignature = rawSign(parts[0] + "." + parts[1]);
        if (!MessageDigest.isEqual(expectedSignature, presentedSignature)) {
            throw unauthorized();
        }

        Map<String, Object> claims = readJson(parts[1]);
        String subject = requiredString(claims, "sub");
        String tokenIssuer = requiredString(claims, "iss");
        String tokenAudience = requiredString(claims, "aud");
        long issuedAtSeconds = requiredNumber(claims, "iat");
        long expiresAtSeconds = requiredNumber(claims, "exp");
        List<String> roles = requiredRoles(claims);
        List<String> permissions = requiredPermissions(claims);

        if (!issuer.equals(tokenIssuer) || !audience.equals(tokenAudience)) {
            throw unauthorized();
        }
        Instant expiresAt = Instant.ofEpochSecond(expiresAtSeconds);
        if (!expiresAt.isAfter(clock.instant())) {
            throw unauthorized();
        }

        return new JwtClaims(subject, tokenIssuer, tokenAudience,
                Instant.ofEpochSecond(issuedAtSeconds), expiresAt, roles, permissions);
    }

    private Map<String, Object> readJson(String encoded) {
        try {
            byte[] json = Base64.getUrlDecoder().decode(encoded);
            Map<String, Object> value = objectMapper.readValue(json, new TypeReference<>() {
            });
            if (value == null) {
                throw unauthorized();
            }
            return value;
        } catch (BareZenException exception) {
            throw exception;
        } catch (RuntimeException exception) {
            throw unauthorized();
        }
    }

    private String encodeJson(Map<String, Object> value) {
        try {
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(objectMapper.writeValueAsBytes(value));
        } catch (RuntimeException exception) {
            throw new IllegalStateException("JWT 编码失败", exception);
        }
    }

    private byte[] rawSign(String signingInput) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(secret, HMAC_ALGORITHM));
            return mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException | InvalidKeyException exception) {
            throw new IllegalStateException("JWT 签名初始化失败", exception);
        }
    }

    private String requiredString(Map<String, Object> claims, String name) {
        Object value = claims.get(name);
        if (!(value instanceof String text) || text.isBlank()) {
            throw unauthorized();
        }
        return text;
    }

    private long requiredNumber(Map<String, Object> claims, String name) {
        Object value = claims.get(name);
        if (!(value instanceof Number number)) {
            throw unauthorized();
        }
        return number.longValue();
    }

    private List<String> requiredRoles(Map<String, Object> claims) {
        Object value = claims.get("roles");
        if (!(value instanceof List<?> rawRoles)) {
            throw unauthorized();
        }
        List<String> roles = new ArrayList<>(rawRoles.size());
        for (Object rawRole : rawRoles) {
            if (!(rawRole instanceof String role) || role.isBlank()) {
                throw unauthorized();
            }
            roles.add(role);
        }
        return List.copyOf(roles);
    }

    private List<String> requiredPermissions(Map<String, Object> claims) {
        // perms 声明缺省视为空集合，兼容旧令牌；存在但格式错误视为未认证
        Object value = claims.get("perms");
        if (value == null) {
            return List.of();
        }
        if (!(value instanceof List<?> rawPermissions)) {
            throw unauthorized();
        }
        List<String> permissions = new ArrayList<>(rawPermissions.size());
        for (Object rawPermission : rawPermissions) {
            if (!(rawPermission instanceof String permission) || permission.isBlank()) {
                throw unauthorized();
            }
            permissions.add(permission);
        }
        return List.copyOf(permissions);
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(message);
        }
        return value;
    }

    private static BareZenException unauthorized() {
        return new BareZenException(CommonErrorCode.UNAUTHORIZED, "认证凭证无效或已过期");
    }
}