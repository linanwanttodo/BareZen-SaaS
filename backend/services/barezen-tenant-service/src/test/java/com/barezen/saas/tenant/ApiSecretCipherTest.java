package com.barezen.saas.tenant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.barezen.saas.tenant.application.ApiSecretCipher;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class ApiSecretCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString(
            "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8));

    private ApiSecretCipher cipher(String profile) {
        MockEnvironment environment = new MockEnvironment();
        if (profile != null) {
            environment.setActiveProfiles(profile);
        }
        return new ApiSecretCipher(KEY, environment);
    }

    @Test
    void encryptsWithRandomIvAndDecryptsBack() {
        ApiSecretCipher cipher = cipher("prod");

        assertTrue(cipher.isEnabled());
        String first = cipher.encrypt("bz_sk_test-secret-1234");
        String second = cipher.encrypt("bz_sk_test-secret-1234");

        assertTrue(first.startsWith("enc:v1:"));
        assertNotEquals(first, second, "每次加密应使用不同随机 IV");
        assertFalse(first.contains("bz_sk_test-secret-1234"));
        assertEquals("bz_sk_test-secret-1234", cipher.decrypt(first));
        assertEquals("bz_sk_test-secret-1234", cipher.decrypt(second));
    }

    @Test
    void legacyPlaintextPassesThroughDecrypt() {
        ApiSecretCipher cipher = cipher("prod");

        assertEquals("legacy-plaintext", cipher.decrypt("legacy-plaintext"));
        assertFalse(cipher.isEncrypted("legacy-plaintext"));
    }

    @Test
    void tamperedCiphertextFailsDecrypt() {
        ApiSecretCipher cipher = cipher("prod");
        String encrypted = cipher.encrypt("bz_sk_test-secret-1234");
        String tampered = encrypted.substring(0, encrypted.length() - 2)
                + (encrypted.endsWith("A") ? "BB" : "AA");

        assertThrows(IllegalStateException.class, () -> cipher.decrypt(tampered));
    }

    @Test
    void prodRequiresKeyButDevAllowsPlaintext() {
        MockEnvironment prod = new MockEnvironment();
        prod.setActiveProfiles("prod");
        assertThrows(IllegalStateException.class,
                () -> new ApiSecretCipher("", prod));

        MockEnvironment dev = new MockEnvironment();
        dev.setActiveProfiles("dev");
        ApiSecretCipher plaintext = new ApiSecretCipher("", dev);
        assertFalse(plaintext.isEnabled());
        assertEquals("plain", plaintext.encrypt("plain"));
    }

    @Test
    void rejectsInvalidKey() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThrows(IllegalStateException.class,
                () -> new ApiSecretCipher("not-base64!!!", environment));
        assertThrows(IllegalStateException.class,
                () -> new ApiSecretCipher(Base64.getEncoder().encodeToString(
                        new byte[16]), environment));
    }
}
