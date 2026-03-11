package com.barezen.saas.common.security.trace;

import java.security.SecureRandom;

/**
 * Trace ID 生成工具。
 *
 * <p>traceId 为 32 位小写十六进制，spanId 为 16 位小写十六进制，符合 W3C Trace Context。
 * 随机性来自内部种子，不依赖全局时间。</p>
 */
public final class TraceIds {

    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final SecureRandom RANDOM = new SecureRandom();

    private TraceIds() {
    }

    /**
     * 生成 32 位小写十六进制 traceId。
     */
    public static String newTraceId() {
        return randomHex(32);
    }

    /**
     * 生成 16 位小写十六进制 spanId。
     */
    public static String newSpanId() {
        return randomHex(16);
    }

    /**
     * 生成 32 位小写十六进制请求关联 ID。
     */
    public static String newRequestId() {
        return randomHex(32);
    }

    private static String randomHex(int length) {
        char[] chars = new char[length];
        for (int i = 0; i < length; i++) {
            chars[i] = HEX[RANDOM.nextInt(16)];
        }
        return new String(chars);
    }
}
