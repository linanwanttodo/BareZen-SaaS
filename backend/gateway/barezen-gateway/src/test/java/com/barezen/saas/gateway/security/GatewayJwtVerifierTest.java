package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

/**
 * 网关 JWT 校验器的直接单测：算法、签发方、受众、时钟偏移与签名完整性。
 */
class GatewayJwtVerifierTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef";

    private GatewayJwtVerifier verifier() {
        GatewayAuthProperties properties = new GatewayAuthProperties();
        properties.setJwtSecret(SECRET);
        return new GatewayJwtVerifier(properties);
    }

    private String token(String header, String claims) {
        try {
            String signingInput = base64(header) + "." + base64(claims);
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            String signature = Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII)));
            return signingInput + "." + signature;
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String base64(String json) {
        return Base64.getUrlEncoder().withoutPadding()
                .encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }

    private String validClaims(String iss, String aud, long expEpochSecond) {
        return "{\"sub\":\"user-1\",\"iss\":\"" + iss + "\",\"aud\":\"" + aud + "\",\"exp\":"
                + expEpochSecond + ",\"roles\":[\"ADMIN\"],\"perms\":[\"TENANT.READ\"]}";
    }

    @Test
    void acceptsWellFormedTokenAndExtractsCaller() {
        long exp = System.currentTimeMillis() / 1000 + 600;
        var caller = verifier().verify(token(
                "{\"alg\":\"HS256\",\"typ\":\"JWT\"}", validClaims("barezen-identity", "barezen-api", exp)));

        assertTrue(caller.isPresent());
        assertEquals("user-1", caller.get().userId());
        assertEquals(List.of("ADMIN"), caller.get().roles());
        assertEquals(List.of("TENANT.READ"), caller.get().permissions());
    }

    @Test
    void rejectsAlgNone() {
        long exp = System.currentTimeMillis() / 1000 + 600;
        // alg=none 时签名段为空串，构造为「三段但第三段为空」即可
        String forged = base64("{\"alg\":\"none\",\"typ\":\"JWT\"}") + "."
                + base64(validClaims("barezen-identity", "barezen-api", exp)) + ".";
        assertFalse(verifier().verify(forged).isPresent());
    }

    @Test
    void rejectsWrongIssuer() {
        long exp = System.currentTimeMillis() / 1000 + 600;
        assertFalse(verifier().verify(token(
                "{\"alg\":\"HS256\",\"typ\":\"JWT\"}",
                validClaims("evil-issuer", "barezen-api", exp))).isPresent());
    }

    @Test
    void rejectsWrongAudience() {
        long exp = System.currentTimeMillis() / 1000 + 600;
        assertFalse(verifier().verify(token(
                "{\"alg\":\"HS256\",\"typ\":\"JWT\"}",
                validClaims("barezen-identity", "evil-audience", exp))).isPresent());
    }

    @Test
    void rejectsTamperedPayload() {
        long exp = System.currentTimeMillis() / 1000 + 600;
        String token = token("{\"alg\":\"HS256\",\"typ\":\"JWT\"}",
                validClaims("barezen-identity", "barezen-api", exp));
        String[] parts = token.split("\\.");
        String tampered = parts[0] + "." + base64(
                validClaims("barezen-identity", "barezen-api", exp)
                        .replace("user-1", "user-2")) + "." + parts[2];
        assertFalse(verifier().verify(tampered).isPresent());
    }

    @Test
    void rejectsExpiredTokenBeyondClockSkew() {
        long exp = System.currentTimeMillis() / 1000 - 600;
        assertFalse(verifier().verify(token(
                "{\"alg\":\"HS256\",\"typ\":\"JWT\"}",
                validClaims("barezen-identity", "barezen-api", exp))).isPresent());
    }

    @Test
    void acceptsTokenWithinClockSkew() {
        GatewayAuthProperties properties = new GatewayAuthProperties();
        properties.setJwtSecret(SECRET);
        properties.setClockSkew(Duration.ofSeconds(120));
        GatewayJwtVerifier verifier = new GatewayJwtVerifier(properties);
        long exp = System.currentTimeMillis() / 1000 - 60;
        assertTrue(verifier.verify(token(
                "{\"alg\":\"HS256\",\"typ\":\"JWT\"}",
                validClaims("barezen-identity", "barezen-api", exp))).isPresent());
    }

    @Test
    void rejectsMalformedTokens() {
        GatewayJwtVerifier verifier = verifier();
        assertFalse(verifier.verify(null).isPresent());
        assertFalse(verifier.verify("").isPresent());
        assertFalse(verifier.verify("abc.def").isPresent());
        assertFalse(verifier.verify("a.b.c.d").isPresent());
    }

    @Test
    void unconfiguredSecretAcceptsNothing() {
        GatewayJwtVerifier verifier = new GatewayJwtVerifier(new GatewayAuthProperties());
        long exp = System.currentTimeMillis() / 1000 + 600;
        assertFalse(verifier.verify(token(
                "{\"alg\":\"HS256\",\"typ\":\"JWT\"}",
                validClaims("barezen-identity", "barezen-api", exp))).isPresent());
        assertFalse(verifier.isConfigured());
    }
}
