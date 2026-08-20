package com.barezen.saas.gateway.security;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Clock;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferLimitException;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

/**
 * 开放 API 请求签名校验。
 *
 * <p>签名串为 {@code METHOD\nPATH\nTIMESTAMP\nNONCE\nBODY_SHA256}，使用
 * 应用密钥做 HMAC-SHA256。时间戳只接受前后 5 分钟内的值，
 * Nonce 在有效期内只能使用一次。旧应用没有签名密钥时仍只按 API Key 认证，
 * 轮换密钥后自动要求签名。</p>
 *
 * <p>Nonce 去重由 {@link NonceStore} 提供：未配置 Redis 时为单实例内存实现，
 * 配置后多网关实例共享占用记录。</p>
 */
@Component
public class OpenApiSignatureVerifier {

    static final String TIMESTAMP_HEADER = "X-BareZen-Timestamp";
    static final String NONCE_HEADER = "X-BareZen-Nonce";
    static final String SIGNATURE_HEADER = "X-BareZen-Signature";

    private static final long WINDOW_SECONDS = 300L;
    private static final long NONCE_TTL_SECONDS = 600L;
    private static final int MAX_BODY_BYTES = 1_048_576;
    private static final Pattern NONCE_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{8,64}$");
    private static final Pattern SIGNATURE_PATTERN = Pattern.compile("^[0-9a-fA-F]{64}$");
    private static final String ALGORITHM = "Hmac" + "SHA256";
    private static final byte[] EMPTY_BODY = new byte[0];

    private final Clock clock;
    private final NonceStore nonceStore;

    public OpenApiSignatureVerifier() {
        this(Clock.systemUTC());
    }

    OpenApiSignatureVerifier(Clock clock) {
        this(clock, new InMemoryNonceStore(clock));
    }

    @org.springframework.beans.factory.annotation.Autowired
    OpenApiSignatureVerifier(NonceStore nonceStore) {
        this(Clock.systemUTC(), nonceStore);
    }

    OpenApiSignatureVerifier(Clock clock, NonceStore nonceStore) {
        this.clock = clock;
        this.nonceStore = nonceStore;
    }

    /**
     * 校验签名并返回可继续下游处理的请求。空结果表示签名缺失或不合法。
     */
    public Mono<Optional<ServerWebExchange>> verify(ServerWebExchange exchange,
                                                    UUID applicationId,
                                                    String secret) {
        var headers = exchange.getRequest().getHeaders();
        String timestamp = trim(headers.getFirst(TIMESTAMP_HEADER));
        String nonce = trim(headers.getFirst(NONCE_HEADER));
        String signature = trim(headers.getFirst(SIGNATURE_HEADER));
        if (timestamp == null || nonce == null || signature == null) {
            return Mono.just(Optional.empty());
        }
        long epochSecond;
        try {
            epochSecond = Long.parseLong(timestamp);
        } catch (NumberFormatException exception) {
            return Mono.just(Optional.empty());
        }
        long now = clock.instant().getEpochSecond();
        if (Math.abs(now - epochSecond) > WINDOW_SECONDS) {
            return Mono.just(Optional.empty());
        }
        if (!NONCE_PATTERN.matcher(nonce).matches()
                || !SIGNATURE_PATTERN.matcher(signature).matches()) {
            return Mono.just(Optional.empty());
        }

        String method = exchange.getRequest().getMethod().name();
        String path = requestTarget(exchange.getRequest());
        return readBody(exchange)
                .flatMap(body -> {
                    if (body.tooLarge()) {
                        return Mono.just(Optional.<ServerWebExchange>empty());
                    }
                    byte[] bytes = body.bytes() == null ? EMPTY_BODY : body.bytes();
                    String canonical = method + "\n" + path + "\n" + timestamp + "\n"
                            + nonce + "\n" + sha256Hex(bytes);
                    if (!matches(secret, canonical, signature)) {
                        release(body);
                        return Mono.just(Optional.<ServerWebExchange>empty());
                    }
                    return reserveNonce(applicationId, nonce)
                            .map(reserved -> {
                                if (!Boolean.TRUE.equals(reserved)) {
                                    release(body);
                                    return Optional.<ServerWebExchange>empty();
                                }
                                return Optional.of(body.buffer() == null
                                        ? exchange
                                        : withCachedBody(exchange, body.buffer()));
                            });
                })
                .onErrorResume(DataBufferLimitException.class,
                        error -> Mono.just(Optional.empty()));
    }

    private Mono<Body> readBody(ServerWebExchange exchange) {
        return DataBufferUtils.join(exchange.getRequest().getBody(), MAX_BODY_BYTES)
                .map(buffer -> new Body(buffer, bytesOf(buffer), false))
                .defaultIfEmpty(Body.EMPTY)
                .onErrorResume(DataBufferLimitException.class,
                        error -> Mono.just(Body.TOO_LARGE));
    }

    private static byte[] bytesOf(DataBuffer buffer) {
        ByteBuffer view = buffer.toByteBuffer();
        byte[] bytes = new byte[view.remaining()];
        view.get(bytes);
        return bytes;
    }

    /**
     * 把已读取的请求体重新交给下游，避免路由再次读取时为空。
     */
    private static ServerWebExchange withCachedBody(ServerWebExchange exchange,
                                                    DataBuffer buffer) {
        ServerHttpRequest decorated = new ServerHttpRequestDecorator(exchange.getRequest()) {
            @Override
            public Flux<DataBuffer> getBody() {
                return Flux.just(buffer);
            }
        };
        return exchange.mutate().request(decorated).build();
    }

    private static void release(Body body) {
        if (body.buffer() != null) {
            DataBufferUtils.release(body.buffer());
        }
    }

    private static boolean matches(String secret, String canonical, String signature) {
        try {
            String expected = hmacHex(secret, canonical);
            return MessageDigest.isEqual(
                    expected.getBytes(StandardCharsets.US_ASCII),
                    signature.toLowerCase(java.util.Locale.ROOT)
                            .getBytes(StandardCharsets.US_ASCII));
        } catch (RuntimeException exception) {
            return false;
        }
    }

    private Mono<Boolean> reserveNonce(UUID applicationId, String nonce) {
        return nonceStore.reserve(applicationId + ":" + nonce, NONCE_TTL_SECONDS);
    }

    /**
     * 参与签名的请求目标：原始路径加原始查询串。
     */
    static String requestTarget(ServerHttpRequest request) {
        String path = request.getURI().getRawPath();
        String query = request.getURI().getRawQuery();
        return query == null || query.isEmpty() ? path : path + "?" + query;
    }

    /**
     * 计算签名串的 HMAC-SHA256 十六进制值。
     */
    static String hmacHex(String secret, String canonical) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            return HexFormat.of().formatHex(
                    mac.doFinal(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("请求签名计算失败", exception);
        }
    }

    /**
     * 请求体 SHA-256 十六进制值，空体固定为空串哈希。
     */
    static String sha256Hex(byte[] body) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(body));
        } catch (Exception exception) {
            throw new IllegalStateException("请求体摘要计算失败", exception);
        }
    }

    private static String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private record Body(DataBuffer buffer, byte[] bytes, boolean tooLarge) {

        static final Body EMPTY = new Body(null, null, false);
        static final Body TOO_LARGE = new Body(null, null, true);
    }
}