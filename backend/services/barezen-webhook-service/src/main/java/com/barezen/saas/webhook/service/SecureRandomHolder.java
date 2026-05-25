package com.barezen.saas.webhook.service;

import java.security.SecureRandom;

/**
 * 共享的安全随机源。
 */
final class SecureRandomHolder {

    static final SecureRandom RANDOM = new SecureRandom();

    private SecureRandomHolder() {
    }
}
