package com.barezen.saas.payment.provider;

import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * RSA2 签名与验签工具，支付宝与微信支付共用。
 */
final class RsaSignatures {

    private static final String ALGORITHM = "SHA256withRSA";

    private RsaSignatures() {
    }

    static PrivateKey privateKey(String base64Pkcs8) {
        try {
            byte[] key = Base64.getDecoder().decode(stripPem(base64Pkcs8));
            return KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(key));
        } catch (Exception exception) {
            throw new IllegalStateException("支付渠道私钥格式不正确", exception);
        }
    }

    static PublicKey publicKey(String base64X509) {
        try {
            byte[] key = Base64.getDecoder().decode(stripPem(base64X509));
            return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(key));
        } catch (Exception exception) {
            throw new IllegalStateException("支付渠道公钥格式不正确", exception);
        }
    }

    static String sign(PrivateKey key, String content) {
        try {
            Signature signature = Signature.getInstance(ALGORITHM);
            signature.initSign(key);
            signature.update(content.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(signature.sign());
        } catch (Exception exception) {
            throw new IllegalStateException("支付渠道签名失败", exception);
        }
    }

    static boolean verify(PublicKey key, String content, String signatureBase64) {
        try {
            Signature signature = Signature.getInstance(ALGORITHM);
            signature.initVerify(key);
            signature.update(content.getBytes(StandardCharsets.UTF_8));
            return signature.verify(Base64.getDecoder().decode(signatureBase64));
        } catch (Exception exception) {
            return false;
        }
    }

    private static String stripPem(String value) {
        return value.replaceAll("-----BEGIN [A-Z ]+-----", "")
                .replaceAll("-----END [A-Z ]+-----", "")
                .replaceAll("\\s", "");
    }
}
