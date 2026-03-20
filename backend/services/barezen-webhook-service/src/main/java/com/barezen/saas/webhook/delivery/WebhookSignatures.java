package com.barezen.saas.webhook.delivery;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Webhook 签名计算。
 *
 * <p>签名覆盖时间戳、事件 ID、事件类型与 payload，接收方必须校验时间窗，
 * 防止替换事件头后重放。输出小写十六进制。</p>
 */
public final class WebhookSignatures {

    private static final String ALGORITHM = "HmacSHA256";

    private WebhookSignatures() {
    }

    /**
     * 计算签名，timestamp 为 Unix 秒字符串。
     */
    public static String sign(String secret, String timestamp, String eventId,
                              String eventType, String payload) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            String content = timestamp + "." + eventId + "." + eventType + "." + payload;
            byte[] digest = mac.doFinal(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("签名算法不可用", exception);
        }
    }
}