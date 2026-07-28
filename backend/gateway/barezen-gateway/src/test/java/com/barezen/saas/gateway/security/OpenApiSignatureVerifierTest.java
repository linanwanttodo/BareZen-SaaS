package com.barezen.saas.gateway.security;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.server.ServerWebExchange;

class OpenApiSignatureVerifierTest {

    private static final String SECRET = "test-secret-key-with-at-least-32-bytes!!";
    private static final UUID APPLICATION_ID =
            UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private static String timestamp() {
        return String.valueOf(NOW.getEpochSecond());
    }

    private static String sign(String method, String path, String body, String nonce) {
        String canonical = method + "\n" + path + "\n" + timestamp() + "\n" + nonce + "\n"
                + OpenApiSignatureVerifier.sha256Hex(body.getBytes(StandardCharsets.UTF_8));
        return OpenApiSignatureVerifier.hmacHex(SECRET, canonical);
    }

    private static MockServerHttpRequest signedPost(String path, String body,
                                                    String nonce, String signature) {
        return MockServerHttpRequest.post(path)
                .header(OpenApiSignatureVerifier.TIMESTAMP_HEADER, timestamp())
                .header(OpenApiSignatureVerifier.NONCE_HEADER, nonce)
                .header(OpenApiSignatureVerifier.SIGNATURE_HEADER, signature)
                .body(body);
    }

    private static Optional<ServerWebExchange> verify(MockServerHttpRequest request) {
        return new OpenApiSignatureVerifier(CLOCK)
                .verify(MockServerWebExchange.from(request), APPLICATION_ID, SECRET)
                .block();
    }

    @Test
    void validSignaturePassesAndKeepsBodyReadable() {
        String path = "/open-api/v1/customers";
        String body = "{\"email\":\"a@example.com\"}";
        String nonce = "nonce-0001";
        Optional<ServerWebExchange> result = verify(
                signedPost(path, body, nonce, sign("POST", path, body, nonce)));

        assertTrue(result.isPresent());
        byte[] cached = DataBufferUtils.join(result.get().getRequest().getBody())
                .map(buffer -> {
                    byte[] bytes = new byte[buffer.readableByteCount()];
                    buffer.read(bytes);
                    return bytes;
                })
                .block();
        assertArrayEquals(body.getBytes(StandardCharsets.UTF_8), cached);
    }

    @Test
    void tamperedBodyIsRejected() {
        String path = "/open-api/v1/customers";
        String nonce = "nonce-0002";
        String signature = sign("POST", path, "{\"email\":\"a@example.com\"}", nonce);

        Optional<ServerWebExchange> result = verify(
                signedPost(path, "{\"email\":\"b@example.com\"}", nonce, signature));

        assertTrue(result.isEmpty());
    }

    @Test
    void staleTimestampIsRejected() {
        String path = "/open-api/v1/customers";
        String body = "{}";
        String nonce = "nonce-0003";
        String stale = String.valueOf(NOW.getEpochSecond() - 301);
        String canonical = "POST\n" + path + "\n" + stale + "\n" + nonce + "\n"
                + OpenApiSignatureVerifier.sha256Hex(body.getBytes(StandardCharsets.UTF_8));
        MockServerHttpRequest request = MockServerHttpRequest.post(path)
                .header(OpenApiSignatureVerifier.TIMESTAMP_HEADER, stale)
                .header(OpenApiSignatureVerifier.NONCE_HEADER, nonce)
                .header(OpenApiSignatureVerifier.SIGNATURE_HEADER,
                        OpenApiSignatureVerifier.hmacHex(SECRET, canonical))
                .body(body);

        assertTrue(verify(request).isEmpty());
    }

    @Test
    void reusedNonceIsRejected() {
        String path = "/open-api/v1/usage/records";
        String body = "{\"quantity\":1}";
        String nonce = "nonce-0004";
        OpenApiSignatureVerifier verifier = new OpenApiSignatureVerifier(CLOCK);
        String signature = sign("POST", path, body, nonce);

        Optional<ServerWebExchange> first = verifier.verify(
                MockServerWebExchange.from(signedPost(path, body, nonce, signature)),
                APPLICATION_ID, SECRET).block();
        Optional<ServerWebExchange> second = verifier.verify(
                MockServerWebExchange.from(signedPost(path, body, nonce, signature)),
                APPLICATION_ID, SECRET).block();

        assertTrue(first.isPresent());
        assertTrue(second.isEmpty());
    }

    @Test
    void missingSignatureHeadersAreRejected() {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get("/open-api/v1/me"));

        assertTrue(new OpenApiSignatureVerifier(CLOCK)
                .verify(exchange, APPLICATION_ID, SECRET).block().isEmpty());
    }

    @Test
    void queryStringIsPartOfSignature() {
        String path = "/open-api/v1/invoices?customerId=abc";
        String nonce = "nonce-0005";
        String signature = sign("GET", path, "", nonce);
        MockServerHttpRequest request = MockServerHttpRequest.get(path)
                .header(OpenApiSignatureVerifier.TIMESTAMP_HEADER, timestamp())
                .header(OpenApiSignatureVerifier.NONCE_HEADER, nonce)
                .header(OpenApiSignatureVerifier.SIGNATURE_HEADER, signature)
                .build();

        assertTrue(verify(request).isPresent());

        MockServerHttpRequest unsignedQuery = MockServerHttpRequest.get(path)
                .header(OpenApiSignatureVerifier.TIMESTAMP_HEADER, timestamp())
                .header(OpenApiSignatureVerifier.NONCE_HEADER, "nonce-0006")
                .header(OpenApiSignatureVerifier.SIGNATURE_HEADER,
                        sign("GET", "/open-api/v1/invoices", "", "nonce-0006"))
                .build();

        assertTrue(verify(unsignedQuery).isEmpty());
    }

    @Test
    void emptyBodyDigestMatchesGetWithoutBody() {
        String path = "/open-api/v1/me";
        String nonce = "nonce-0007";
        String signature = sign("GET", path, "", nonce);
        MockServerHttpRequest request = MockServerHttpRequest.get(path)
                .header(OpenApiSignatureVerifier.TIMESTAMP_HEADER, timestamp())
                .header(OpenApiSignatureVerifier.NONCE_HEADER, nonce)
                .header(OpenApiSignatureVerifier.SIGNATURE_HEADER, signature)
                .build();

        assertTrue(verify(request).isPresent());
    }

    @Test
    void hmacIsStableAndLowercaseHex() {
        String first = OpenApiSignatureVerifier.hmacHex(SECRET, "canonical");
        String second = OpenApiSignatureVerifier.hmacHex(SECRET, "canonical");

        assertTrue(first.equals(second));
        assertTrue(first.matches("^[0-9a-f]{64}$"));
        assertFalse(first.equals(OpenApiSignatureVerifier.hmacHex(SECRET, "other")));
    }
}