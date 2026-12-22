package com.barezen.saas.identity.auth;

import com.barezen.saas.common.web.security.PermissionInterceptor;
import com.barezen.saas.contracts.api.platform.PlatformTenant;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

/**
 * 通过通知服务发送邮箱验证邮件。
 *
 * <p>邮件失败只记录日志，不阻断注册；用户可稍后重新注册触发重发。</p>
 */
@Component
public class NotificationVerificationNotifier implements VerificationNotifier {

    private static final Logger log =
            LoggerFactory.getLogger(NotificationVerificationNotifier.class);
    private static final String TEMPLATE_CODE = "identity-email-verification";
    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(2);
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(5);

    private final RestClient restClient;
    private final String verificationBaseUrl;
    private final boolean enabled;
    private final tools.jackson.databind.ObjectMapper objectMapper =
            JsonMapper.builder().build();

    public NotificationVerificationNotifier(
            @Value("${barezen.clients.notification.base-url:http://127.0.0.1:8090}")
            String baseUrl,
            @Value("${barezen.security.internal-token:}") String internalToken,
            @Value("${barezen.identity.verification.base-url:http://127.0.0.1:5131}")
            String verificationBaseUrl,
            @Value("${barezen.identity.verification.enabled:true}") boolean enabled) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(CONNECT_TIMEOUT);
        requestFactory.setReadTimeout(READ_TIMEOUT);
        RestClient.Builder builder = RestClient.builder()
                .requestInterceptor(
                        new com.barezen.saas.common.web.TracePropagationInterceptor())
                .baseUrl(baseUrl)
                .requestFactory(requestFactory);
        if (internalToken != null && !internalToken.isBlank()) {
            builder.defaultHeader(PermissionInterceptor.INTERNAL_TOKEN_HEADER,
                    internalToken.trim());
        }
        this.restClient = builder.build();
        this.verificationBaseUrl = verificationBaseUrl.endsWith("/")
                ? verificationBaseUrl.substring(0, verificationBaseUrl.length() - 1)
                : verificationBaseUrl;
        this.enabled = enabled;
    }

    @Override
    public void send(VerificationMail mail) {
        if (!enabled) {
            return;
        }
        try {
            String payload = objectMapper.writeValueAsString(Map.of(
                    "displayName", mail.displayName(),
                    "verifyUrl", verifyUrl(mail.token())));
            MessageEnvelope created = restClient.post()
                    .uri("/internal-api/v1/notifications/messages")
                    .body(new CreateMessage(PlatformTenant.PLATFORM_TENANT_ID, mail.email(), TEMPLATE_CODE,
                            payload))
                    .retrieve()
                    .body(MessageEnvelope.class);
            if (created == null || created.data() == null || created.data().id() == null) {
                log.warn("邮箱验证邮件创建失败");
                return;
            }
            restClient.post()
                    .uri("/internal-api/v1/notifications/messages/{id}/send",
                            created.data().id())
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException exception) {
            log.warn("邮箱验证邮件发送失败");
        }
    }

    private String verifyUrl(String token) {
        return verificationBaseUrl + "/verify-email?token="
                + URLEncoder.encode(token, StandardCharsets.UTF_8);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MessageEnvelope(MessageData data) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record MessageData(UUID id) {
    }

    record CreateMessage(UUID tenantId, String recipient, String templateCode, String payload) {
    }
}