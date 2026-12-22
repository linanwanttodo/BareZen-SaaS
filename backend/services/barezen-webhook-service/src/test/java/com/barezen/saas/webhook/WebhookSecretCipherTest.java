package com.barezen.saas.webhook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.webhook.service.WebhookSecretCipher;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class WebhookSecretCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString(
            "0123456789abcdef0123456789abcdef".getBytes(java.nio.charset.StandardCharsets.UTF_8));

    private WebhookSecretCipher cipher(String profile) {
        MockEnvironment environment = new MockEnvironment();
        if (profile != null) {
            environment.setActiveProfiles(profile);
        }
        return new WebhookSecretCipher(KEY, environment);
    }

    @Test
    void encryptsWithRandomIvAndDecryptsBack() {
        WebhookSecretCipher cipher = cipher("prod");

        assertTrue(cipher.isEnabled());
        String first = cipher.encrypt("whsec-test-secret-1234");
        String second = cipher.encrypt("whsec-test-secret-1234");

        assertTrue(first.startsWith("enc:v1:"));
        assertNotEquals(first, second, "每次加密应使用不同随机 IV");
        assertFalse(first.contains("whsec-test-secret-1234"));
        assertEquals("whsec-test-secret-1234", cipher.decrypt(first));
        assertEquals("whsec-test-secret-1234", cipher.decrypt(second));
    }

    @Test
    void legacyPlaintextPassesThroughDecrypt() {
        WebhookSecretCipher cipher = cipher("prod");

        assertEquals("legacy-plaintext", cipher.decrypt("legacy-plaintext"));
        assertFalse(cipher.isEncrypted("legacy-plaintext"));
    }

    @Test
    void tamperedCiphertextFailsDecrypt() {
        WebhookSecretCipher cipher = cipher("prod");
        String encrypted = cipher.encrypt("whsec-test-secret-1234");
        String tampered = encrypted.substring(0, encrypted.length() - 2)
                + (encrypted.endsWith("A") ? "BB" : "AA");

        assertThrows(IllegalStateException.class, () -> cipher.decrypt(tampered));
    }

    @Test
    void prodRequiresKeyButDevAllowsPlaintext() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class,
                () -> new WebhookSecretCipher("", prod));

        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");
        WebhookSecretCipher plaintext = new WebhookSecretCipher("", dev);
        assertFalse(plaintext.isEnabled());
        assertEquals("plain", plaintext.encrypt("plain"));
    }

    @Test
    void rejectsInvalidKey() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class,
                () -> new WebhookSecretCipher("not-base64!!!", environment));
        assertThrows(IllegalStateException.class,
                () -> new WebhookSecretCipher(Base64.getEncoder().encodeToString(
                        new byte[16]), environment));
    }
}
