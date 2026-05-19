package com.barezen.saas.gateway.security;

import com.barezen.saas.common.web.security.PermissionInterceptor;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;

/**
 * 调用租户服务校验开放 API Key。
 *
 * <p>只缓存单个请求的结果，不做本地缓存；租户服务是唯一事实来源。</p>
 */
@Component
public class TenantApiKeyVerifier implements ApiKeyVerifier {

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
                .uri("/internal-api/v1/tenants/applications/verify")
                .header("X-Api-Key", apiKey);
        if (!internalToken.isEmpty()) {
            request = request.header(PermissionInterceptor.INTERNAL_TOKEN_HEADER, internalToken);
        }
        return request.retrieve()
                .bodyToMono(RESPONSE_TYPE)
                .timeout(TIMEOUT)
                .map(envelope -> envelope.data() == null ? Optional.<Identity>empty()
                        : Optional.of(new Identity(envelope.data().tenantId(),
                                envelope.data().id())))
                .onErrorReturn(Optional.empty());
    }

    /**
     * 租户服务统一响应，只取应用标识字段。
     */
    record ApiEnvelope(ApplicationData data) {
    }

    /**
     * 应用标识字段。
     */
    record ApplicationData(UUID id, UUID tenantId) {
    }
}
