package com.barezen.saas.webhook.service;

import com.barezen.saas.webhook.endpoint.WebhookEndpointEntity;
import com.barezen.saas.webhook.endpoint.WebhookEndpointRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 启动时把存量明文 Webhook 签名密钥加密为密文。
 */
@Component
public class WebhookSecretBackfill {

    private static final Logger log = LoggerFactory.getLogger(WebhookSecretBackfill.class);

    private final WebhookEndpointRepository endpointRepository;
    private final WebhookSecretCipher cipher;

    public WebhookSecretBackfill(WebhookEndpointRepository endpointRepository,
                                 WebhookSecretCipher cipher) {
        this.endpointRepository = endpointRepository;
        this.cipher = cipher;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public int backfillLegacySecrets() {
        if (!cipher.isEnabled()) {
            return 0;
        }
        int migrated = 0;
        for (WebhookEndpointEntity endpoint : endpointRepository.findAll()) {
            String stored = endpoint.getSecret();
            if (stored == null || cipher.isEncrypted(stored)) {
                continue;
            }
            endpoint.setSecret(cipher.encrypt(stored));
            endpointRepository.save(endpoint);
            migrated++;
        }
        if (migrated > 0) {
            endpointRepository.flush();
            log.info("已加密存量 Webhook 端点密钥: count={}", migrated);
        }
        return migrated;
    }
}
