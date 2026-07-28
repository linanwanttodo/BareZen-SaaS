package com.barezen.saas.gateway.security;

import java.util.Optional;
import java.util.UUID;
import reactor.core.publisher.Mono;

/**
 * 开放 API Key 校验。
 */
public interface ApiKeyVerifier {

    Mono<Optional<Identity>> verify(String apiKey);

    /**
     * 校验通过后的应用身份。签名密钥为空表示旧应用，仍按 Key 认证。
     */
    record Identity(UUID tenantId, UUID applicationId, String apiSecret) {
    }
}
