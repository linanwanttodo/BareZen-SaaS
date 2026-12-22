package com.barezen.saas.tenant.application;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 开放 API 应用签名密钥的静态加密。
 *
 * <p>密钥配置为非 dev 环境必填的 Base64 编码 32 字节主密钥；密文格式为
 * {@code enc:v1:<base64(iv || ciphertext+tag)>}，使用 AES-256-GCM 与随机 12 字节 IV。
 * 读取到不带前缀的旧值按明文兼容，待回填任务迁移后统一为密文。</p>
 */
@Component
public class ApiSecretCipher {

    public static final String PREFIX = "enc:v1:";
    private static final int IV_LENGTH = 12;
    private static final int KEY_LENGTH = 32;
    private static final int TAG_BITS = 128;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final SecretKeySpec keySpec;

    public ApiSecretCipher(
            @Value("${barezen.tenant.api-secret-encryption-key:}") String encodedKey,
            Environment environment) {
        String trimmed = encodedKey == null ? "" : encodedKey.trim();
        if (trimmed.isEmpty()) {
            if (!isDev(environment)) {
                throw new IllegalStateException(
                        "非 dev 环境必须配置 barezen.tenant.api-secret-encryption-key（Base64 32 字节）");
            }
            this.keySpec = null;
            return;
        }
        byte[] keyBytes;
        try {
            keyBytes = Base64.getDecoder().decode(trimmed);
        } catch (IllegalArgumentException exception) {
            throw new IllegalStateException(
                    "barezen.tenant.api-secret-encryption-key 必须是合法 Base64", exception);
        }
        if (keyBytes.length != KEY_LENGTH) {
            throw new IllegalStateException(
                    "barezen.tenant.api-secret-encryption-key 解码后必须为 32 字节");
        }
        this.keySpec = new SecretKeySpec(keyBytes, "AES");
    }

    public boolean isEnabled() {
        return keySpec != null;
    }

    public boolean isEncrypted(String stored) {
        return stored != null && stored.startsWith(PREFIX);
    }

    public String encrypt(String plaintext) {
        if (plaintext == null || keySpec == null || isEncrypted(plaintext)) {
            return plaintext;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + ciphertext.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(ciphertext, 0, combined, iv.length, ciphertext.length);
            return PREFIX + Base64.getEncoder().encodeToString(combined);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("应用签名密钥加密失败", exception);
        }
    }

    public String decrypt(String stored) {
        if (stored == null || !isEncrypted(stored)) {
            return stored;
        }
        if (keySpec == null) {
            throw new IllegalStateException("存在加密的应用签名密钥但未配置解密主密钥");
        }
        try {
            byte[] combined = Base64.getDecoder().decode(stored.substring(PREFIX.length()));
            if (combined.length <= IV_LENGTH) {
                throw new IllegalStateException("应用签名密钥密文格式不正确");
            }
            byte[] iv = new byte[IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, IV_LENGTH);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(TAG_BITS, iv));
            byte[] plaintext = cipher.doFinal(combined, IV_LENGTH,
                    combined.length - IV_LENGTH);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException | IllegalArgumentException exception) {
            throw new IllegalStateException("应用签名密钥解密失败", exception);
        }
    }

    private static boolean isDev(Environment environment) {
        String[] profiles = environment.getActiveProfiles();
        return profiles.length == 1
                && profiles[0].toLowerCase(Locale.ROOT).equals("dev");
    }
}
