package com.barezen.saas.common.web.security;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import com.barezen.saas.common.web.TracePropagationInterceptor;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * 通过租户服务校验成员关系。
 *
 * <p>连接与读取各 2 秒；租户服务明确返回不存在按非成员处理，
 * 其余失败按依赖不可用处理并抛出 503，避免把故障折叠成越权放行。</p>
 */
public class TenantMembershipHttpClient implements TenantMembershipResolver {

    private static final Logger log = LoggerFactory.getLogger(TenantMembershipHttpClient.class);
    private static final Duration TIMEOUT = Duration.ofSeconds(2);

    private final RestClient restClient;

    public TenantMembershipHttpClient(String baseUrl, String internalToken) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(TIMEOUT);
        requestFactory.setReadTimeout(TIMEOUT);
        RestClient.Builder builder = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .requestInterceptor(new TracePropagationInterceptor());
        if (internalToken != null && !internalToken.isBlank()) {
            builder.defaultHeader(PermissionInterceptor.INTERNAL_TOKEN_HEADER,
                    internalToken.trim());
        }
        this.restClient = builder.build();
    }

    @Override
    public boolean isMember(UUID tenantId, UUID userId) {
        if (tenantId == null || userId == null) {
            return false;
        }
        try {
            restClient.get()
                    .uri("/internal-api/v1/tenants/{tenantId}/members/{userId}/membership",
                            tenantId, userId)
                    .retrieve()
                    .toBodilessEntity();
            return true;
        } catch (HttpClientErrorException.NotFound exception) {
            return false;
        } catch (RestClientException exception) {
            log.warn("校验租户成员关系失败，按依赖不可用处理: tenantId={}", tenantId);
            throw new BareZenException(CommonErrorCode.SERVICE_UNAVAILABLE,
                    "租户服务暂时不可用", Map.of("service", "租户服务"), exception);
        }
    }
}