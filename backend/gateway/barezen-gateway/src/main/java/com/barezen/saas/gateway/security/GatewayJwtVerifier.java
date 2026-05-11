package com.barezen.saas.gateway.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * 网关侧 HS256 令牌校验。
 *
 * <p>只接受与身份服务一致的签名、签发方和受众；任何异常都视为未认证，
 * 不向客户端说明具体失败原因。</p>
 */
@Component
public class GatewayJwtVerifier {

    private static final int MIN_SECRET_BYTES = 32;

    private final ObjectMapper objectMapper = JsonMapper.builder().build();
    private final GatewayAuthProperties properties;
    private final byte[] secret;

    public GatewayJwtVerifier(GatewayAuthProperties properties) {
        this.properties = properties;
        String configured = properties.getJwtSecret();
        if (configured == null || configured.isBlank()) {
            this.secret = new byte[0];
        } else {
            this.secret = configured.getBytes(StandardCharsets.UTF_8);
        }
    }

    public boolean isConfigured() {
        return secret.length >= MIN_SECRET_BYTES;
    }

    /**
     * 校验令牌并返回调用者信息。
     */
    public Optional<Caller> verify(String token) {
        if (!isConfigured() || token == null || token.isBlank()) {
            return Optional.empty();
        }
        String[] parts = token.split("\\.", -1);
        if (parts.length != 3 || parts[0].isEmpty() || parts[1].isEmpty() || parts[2].isEmpty()) {
            return Optional.empty();
        }
        try {
            Map<String, Object> header = readJson(parts[0]);
            if (!"HS256".equals(header.get("alg"))) {
                return Optional.empty();
            }
            byte[] presented = Base64.getUrlDecoder().decode(parts[2]);
            byte[] expected = sign(parts[0] + "." + parts[1]);
            if (!MessageDigest.isEqual(expected, presented)) {
                return Optional.empty();
            }

            Map<String, Object> claims = readJson(parts[1]);
            if (!properties.getIssuer().equals(claims.get("iss"))
                    || !properties.getAudience().equals(claims.get("aud"))) {
                return Optional.empty();
            }
            String subject = stringClaim(claims, "sub");
            long expiresAt = numberClaim(claims, "exp");
            Instant deadline = Instant.ofEpochSecond(expiresAt).plus(properties.getClockSkew());
            if (!deadline.isAfter(Instant.now())) {
                return Optional.empty();
            }
            List<String> roles = claims.get("roles") instanceof List<?> raw
                    ? raw.stream().map(String::valueOf).toList()
                    : List.of();
            List<String> permissions = claims.get("perms") instanceof List<?> rawPerms
                    ? rawPerms.stream().map(String::valueOf).toList()
                    : List.of();
            return Optional.of(new Caller(subject, roles, permissions));
        } catch (RuntimeException exception) {
            return Optional.empty();
        }
    }

    private Map<String, Object> readJson(String encoded) {
        byte[] json = Base64.getUrlDecoder().decode(encoded);
        Map<String, Object> value = objectMapper.readValue(json, new TypeReference<>() {
        });
        if (value == null) {
            throw new IllegalArgumentException("令牌内容为空");
        }
        return value;
    }

    private byte[] sign(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return mac.doFinal(input.getBytes(StandardCharsets.US_ASCII));
        } catch (Exception exception) {
            throw new IllegalStateException("令牌校验失败", exception);
        }
    }

    private static String stringClaim(Map<String, Object> claims, String name) {
        Object value = claims.get(name);
        if (!(value instanceof String text) || text.isBlank()) {
            throw new IllegalArgumentException("缺少声明 " + name);
        }
        return text;
    }

    private static long numberClaim(Map<String, Object> claims, String name) {
        Object value = claims.get(name);
        if (!(value instanceof Number number)) {
            throw new IllegalArgumentException("缺少声明 " + name);
        }
        return number.longValue();
    }

    /**
     * 已认证调用者。
     */
    public record Caller(String userId, List<String> roles, List<String> permissions) {
    }
}