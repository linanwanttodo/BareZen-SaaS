package com.barezen.saas.gateway.security;

import com.barezen.saas.common.web.security.PermissionInterceptor;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

/**
 * 调用租户服务校验开放 API Key。
 *
 * <p>只缓存单个请求的结果，不做本地缓存；租户服务是唯一事实来源。
 * Key 不存在（401/404）按无效 Key 处理；下游 403、5xx、超时与连接失败
 * 按依赖不可用处理，抛出 {@link TenantVerifierUnavailableException}，
 * 由网关返回 503 并告警，避免把配置错误折叠成所有请求未认证。</p>
 */
@Component
public class TenantApiKeyVerifier implements ApiKeyVerifier {

    private static final Logger log = LoggerFactory.getLogger(TenantApiKeyVerifier.class);

    private static final Duration TIMEOUT = Duration.ofSeconds(2);
    private static final ParameterizedTypeReference<ApiEnvelope> RESPONSE_TYPE =
            new ParameterizedTypeReference<>() {
            };

    private final WebClient webClient;
    private final String internalToken;

    public TenantApiKeyVerifier(
            WebClient.Builder builder,
            @Value("${barezen.gateway.tenant-uri:http://127.0.0.1:8082}") String tenantUri,
            @Value("${barezen.security.internal-token:}") String internalToken) {
        this.webClient = builder.baseUrl(tenantUri).build();
        this.internalToken = internalToken == null ? "" : internalToken.trim();
    }

    @Override
    public Mono<Optional<Identity>> verify(String apiKey) {
        WebClient.RequestHeadersSpec<?> request = webClient.get()
                .uri("/internal-api/v1/open-api-applications/verify")
                .header("X-Api-Key", apiKey);
        if (!internalToken.isEmpty()) {
            request = request.header(PermissionInterceptor.INTERNAL_TOKEN_HEADER, internalToken);
        }
        return request.retrieve()
                .bodyToMono(RESPONSE_TYPE)
                .map(envelope -> envelope.data() == null ? Optional.<Identity>empty()
                        : Optional.of(new Identity(envelope.data().tenantId(),
                                envelope.data().id(), envelope.data().apiSecret())))
                .timeout(TIMEOUT)
                .onErrorResume(this::onVerifyFailure);
    }

    /**
     * 只有租户服务明确判定 Key 不存在才按无效 Key 处理，其余按依赖不可用上抛。
     */
    private Mono<Optional<Identity>> onVerifyFailure(Throwable error) {
        if (error instanceof WebClientResponseException response
                && (response.getStatusCode() == HttpStatus.UNAUTHORIZED
                        || response.getStatusCode() == HttpStatus.NOT_FOUND)) {
            return Mono.just(Optional.empty());
        }
        log.warn("租户服务校验开放 API Key 失败，按依赖不可用处理: {}", error.toString());
        return Mono.error(new TenantVerifierUnavailableException("租户服务暂时不可用", error));
    }

    /**
     * 租户服务统一响应，只取应用标识字段。
     */
    record ApiEnvelope(ApplicationData data) {
    }

    /**
     * 应用标识字段。签名密钥只在内部校验接口返回，用于网关验签。
     */
    record ApplicationData(UUID id, UUID tenantId, String apiSecret) {
    }
}
