package com.barezen.saas.tenant.application;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 启动时把存量明文应用签名密钥加密为密文。
 */
@Component
public class ApiSecretBackfill {

    private static final Logger log = LoggerFactory.getLogger(ApiSecretBackfill.class);

    private final TenantApplicationRepository applicationRepository;
    private final ApiSecretCipher cipher;

    public ApiSecretBackfill(TenantApplicationRepository applicationRepository,
                             ApiSecretCipher cipher) {
        this.applicationRepository = applicationRepository;
        this.cipher = cipher;
    }

    @EventListener(ApplicationReadyEvent.class)
    @Transactional
    public int backfillLegacySecrets() {
        if (!cipher.isEnabled()) {
            return 0;
        }
        int migrated = 0;
        for (TenantApplicationEntity application : applicationRepository.findAll()) {
            String stored = application.getApiSecret();
            if (stored == null || cipher.isEncrypted(stored)) {
                continue;
            }
            application.setApiSecret(cipher.encrypt(stored));
            applicationRepository.save(application);
            migrated++;
        }
        if (migrated > 0) {
            applicationRepository.flush();
            log.info("已加密存量应用签名密钥: count={}", migrated);
        }
        return migrated;
    }
}
