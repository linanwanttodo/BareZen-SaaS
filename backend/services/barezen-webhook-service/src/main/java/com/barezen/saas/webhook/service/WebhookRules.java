package com.barezen.saas.webhook.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import tools.jackson.databind.json.JsonMapper;

/**
 * Webhook 领域规则：端点、事件、payload 与重试退避校验。
 */
public final class WebhookRules {

    public static final String ENDPOINT_ACTIVE = "ACTIVE";
    public static final String ENDPOINT_DISABLED = "DISABLED";

    public static final String DELIVERY_PENDING = "PENDING";
    public static final String DELIVERY_SENDING = "SENDING";
    public static final String DELIVERY_DELIVERED = "DELIVERED";
    public static final String DELIVERY_RETRYING = "RETRYING";
    public static final String DELIVERY_EXHAUSTED = "EXHAUSTED";

    public static final int MAX_ATTEMPTS = 5;
    public static final int MAX_URL_LENGTH = 500;
    public static final int MIN_SECRET_LENGTH = 16;
    public static final int MAX_SECRET_LENGTH = 100;
    public static final int MIN_EVENT_ID_LENGTH = 8;
    public static final int MAX_EVENT_ID_LENGTH = 100;
    public static final int MAX_EVENT_TYPE_LENGTH = 100;
    public static final int MAX_PAYLOAD_LENGTH = 10000;
    public static final int MAX_EVENTS_LENGTH = 500;
    public static final int MAX_LAST_ERROR_LENGTH = 300;

    // 接收方短故障不应在几十秒内耗尽重试：30 秒、2 分、10 分、1 小时、6 小时
    private static final long[] BACKOFF_MILLIS = {30_000L, 120_000L, 600_000L,
            3_600_000L, 21_600_000L};
    private static final Pattern EVENT_PATTERN = Pattern.compile("^[a-z][a-z0-9._-]{2,80}$");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";
    private static final String URL_HINT = "地址必须是 http/https 且长度不超过500";
    private static final String SECRET_HINT = "密钥长度需在16到100之间";
    private static final String EVENTS_HINT = "至少一个事件，每个事件需匹配 ^[a-z][a-z0-9._-]{2,80}$";
    private static final String EVENT_ID_HINT = "事件 ID 长度需在8到100之间";
    private static final String EVENT_TYPE_HINT = "事件类型不能为空且不能超过100个字符";
    private static final String PAYLOAD_HINT = "payload 必须是长度不超过10000的 JSON 文本";

    private WebhookRules() {
    }

    /**
     * 校验端点地址：只允许 http/https，长度不超过 500。
     */
    public static String requireUrl(String rawUrl) {
        String url = rawUrl == null ? "" : rawUrl.trim();
        if (url.isEmpty() || url.length() > MAX_URL_LENGTH) {
            throw invalid("url", URL_HINT);
        }
        try {
            URI uri = new URI(url);
            String scheme = uri.getScheme();
            if (scheme == null
                    || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))
                    || uri.getHost() == null
                    || uri.getHost().isBlank()) {
                throw invalid("url", URL_HINT);
            }
        } catch (URISyntaxException exception) {
            throw invalid("url", URL_HINT);
        }
        return url;
    }

    /**
     * 校验密钥长度 16 到 100，保留原始内容。
     */
    public static String requireSecret(String secret) {
        if (secret == null
                || secret.length() < MIN_SECRET_LENGTH
                || secret.length() > MAX_SECRET_LENGTH) {
            throw invalid("secret", SECRET_HINT);
        }
        return secret;
    }

    /**
     * 校验事件列表，去重并保持顺序，返回逗号分隔的存储值。
     */
    public static String requireEvents(List<String> events) {
        if (events == null || events.isEmpty()) {
            throw invalid("events", EVENTS_HINT);
        }
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String event : events) {
            String value = event == null ? "" : event.trim();
            if (!EVENT_PATTERN.matcher(value).matches()) {
                throw invalid("events", EVENTS_HINT);
            }
            normalized.add(value);
        }
        String joined = String.join(",", normalized);
        if (joined.length() > MAX_EVENTS_LENGTH) {
            throw invalid("events", EVENTS_HINT);
        }
        return joined;
    }

    /**
     * 拆分存储的事件列表。
     */
    public static List<String> splitEvents(String storedEvents) {
        if (storedEvents == null || storedEvents.isBlank()) {
            return List.of();
        }
        List<String> events = new ArrayList<>();
        for (String event : storedEvents.split(",")) {
            if (!event.isBlank()) {
                events.add(event);
            }
        }
        return List.copyOf(events);
    }

    /**
     * 端点订阅列表中包含该事件类型时才允许投递。
     */
    public static boolean supportsEvent(String storedEvents, String eventType) {
        return splitEvents(storedEvents).contains(eventType);
    }

    /**
     * 校验事件 ID 长度 8 到 100。
     */
    public static String requireEventId(String rawEventId) {
        String eventId = rawEventId == null ? "" : rawEventId.trim();
        if (eventId.length() < MIN_EVENT_ID_LENGTH || eventId.length() > MAX_EVENT_ID_LENGTH) {
            throw invalid("eventId", EVENT_ID_HINT);
        }
        return eventId;
    }

    /**
     * 校验事件类型非空且不超过 100 个字符。
     */
    public static String requireEventType(String rawEventType) {
        String eventType = rawEventType == null ? "" : rawEventType.trim();
        if (eventType.isEmpty() || eventType.length() > MAX_EVENT_TYPE_LENGTH) {
            throw invalid("eventType", EVENT_TYPE_HINT);
        }
        return eventType;
    }

    /**
     * 校验 payload 长度并确认可以被 Jackson 解析。
     */
    public static String requirePayload(String payload) {
        if (payload == null || payload.length() > MAX_PAYLOAD_LENGTH) {
            throw invalid("payload", PAYLOAD_HINT);
        }
        try {
            JSON.readTree(payload);
        } catch (RuntimeException exception) {
            throw invalid("payload", PAYLOAD_HINT);
        }
        return payload;
    }

    /**
     * 第 attempt 次投递失败后的退避毫秒数，超过最大次数返回 -1。
     */
    public static long backoffMillis(int attempt) {
        if (attempt < 1) {
            throw new IllegalArgumentException("投递次数从 1 开始");
        }
        if (attempt > MAX_ATTEMPTS) {
            return -1L;
        }
        return BACKOFF_MILLIS[attempt - 1];
    }

    /**
     * 生成 secret 掩码，不返回原文。
     */
    public static String maskSecret(String secret) {
        if (secret == null || secret.length() <= 8) {
            return "********";
        }
        return secret.substring(0, 2) + "********" + secret.substring(secret.length() - 2);
    }

    /**
     * 校验必填 ID。
     */
    public static UUID requireId(UUID id, String field, String label) {
        if (id == null) {
            throw invalid(field, label + "不能为空");
        }
        return id;
    }

    /**
     * 截断安全错误文案，避免超过数据库列长度。
     */
    public static String truncateError(String message) {
        if (message == null || message.isBlank()) {
            return "投递失败";
        }
        return message.length() <= MAX_LAST_ERROR_LENGTH
                ? message : message.substring(0, MAX_LAST_ERROR_LENGTH);
    }

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}