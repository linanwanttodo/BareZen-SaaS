package com.barezen.saas.notification.service;

import com.barezen.saas.common.core.error.BareZenException;
import com.barezen.saas.common.core.error.CommonErrorCode;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 通知领域规则：模板、收件人、payload 与消息状态校验。
 */
public final class NotificationRules {

    public static final String CHANNEL_EMAIL = "EMAIL";

    public static final String MESSAGE_PENDING = "PENDING";
    public static final String MESSAGE_SENDING = "SENDING";
    public static final String MESSAGE_SENT = "SENT";
    public static final String MESSAGE_FAILED = "FAILED";

    public static final int MAX_CODE_LENGTH = 49;
    public static final int MAX_CHANNEL_LENGTH = 20;
    public static final int MAX_SUBJECT_LENGTH = 200;
    public static final int MAX_BODY_LENGTH = 5000;
    public static final int MAX_RECIPIENT_LENGTH = 320;
    public static final int MAX_PAYLOAD_LENGTH = 2000;
    public static final int MAX_LAST_ERROR_LENGTH = 300;

    private static final Pattern CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9-]{1,48}$");
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");

    private static final String INVALID_ARGUMENT_MESSAGE = "请求参数不合法";
    private static final String CODE_HINT = "编码需匹配 ^[a-z][a-z0-9-]{1,48}$";
    private static final String CHANNEL_HINT = "渠道只允许 EMAIL";
    private static final String SUBJECT_HINT = "主题不能为空且长度不超过200";
    private static final String BODY_HINT = "正文不能为空且长度不超过5000";
    private static final String RECIPIENT_HINT = "收件人必须是合法邮箱且长度不超过320";
    private static final String PAYLOAD_HINT = "payload 长度不能超过2000";

    private NotificationRules() {
    }

    /**
     * 校验模板编码，返回原值。
     */
    public static String requireCode(String rawCode) {
        String code = rawCode == null ? "" : rawCode.trim();
        if (!CODE_PATTERN.matcher(code).matches()) {
            throw invalid("code", CODE_HINT);
        }
        return code;
    }

    /**
     * 校验渠道，当前只支持 EMAIL。
     */
    public static String requireChannel(String rawChannel) {
        String channel = rawChannel == null ? "" : rawChannel.trim();
        if (!CHANNEL_EMAIL.equals(channel)) {
            throw invalid("channel", CHANNEL_HINT);
        }
        return channel;
    }

    /**
     * 校验模板主题，去除首尾空白后长度需在 1 到 200 之间。
     */
    public static String requireSubject(String rawSubject) {
        String subject = rawSubject == null ? "" : rawSubject.trim();
        if (subject.isEmpty() || subject.length() > MAX_SUBJECT_LENGTH) {
            throw invalid("subject", SUBJECT_HINT);
        }
        return subject;
    }

    /**
     * 校验模板正文，保留原始内容，长度需在 1 到 5000 之间。
     */
    public static String requireBody(String body) {
        if (body == null || body.isBlank() || body.length() > MAX_BODY_LENGTH) {
            throw invalid("body", BODY_HINT);
        }
        return body;
    }

    /**
     * 校验收件人邮箱，长度不超过 320。
     */
    public static String requireRecipient(String rawRecipient) {
        String recipient = rawRecipient == null ? "" : rawRecipient.trim();
        if (recipient.isEmpty()
                || recipient.length() > MAX_RECIPIENT_LENGTH
                || !EMAIL_PATTERN.matcher(recipient).matches()) {
            throw invalid("recipient", RECIPIENT_HINT);
        }
        return recipient;
    }

    /**
     * 校验 payload，可为空；内容按不透明文本原样保存。
     */
    public static String optionalPayload(String payload) {
        if (payload == null) {
            return null;
        }
        if (payload.length() > MAX_PAYLOAD_LENGTH) {
            throw invalid("payload", PAYLOAD_HINT);
        }
        return payload;
    }

    /**
     * 消息处于 PENDING 或 FAILED 时才允许抢占发送。
     */
    public static boolean canSend(String status) {
        return MESSAGE_PENDING.equals(status) || MESSAGE_FAILED.equals(status);
    }

    /**
     * 生成收件人掩码，日志中不得出现完整邮箱。
     */
    public static String maskRecipient(String recipient) {
        if (recipient == null || recipient.isBlank()) {
            return "***";
        }
        int at = recipient.indexOf('@');
        if (at <= 0 || at == recipient.length() - 1) {
            return "***";
        }
        String local = recipient.substring(0, at);
        String maskedLocal = local.length() == 1 ? "*" : local.charAt(0) + "***";
        return maskedLocal + recipient.substring(at);
    }

    /**
     * 截断安全错误文案，避免超过数据库列长度。
     */
    public static String truncateError(String message) {
        if (message == null || message.isBlank()) {
            return "通知发送失败";
        }
        return message.length() <= MAX_LAST_ERROR_LENGTH
                ? message : message.substring(0, MAX_LAST_ERROR_LENGTH);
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

    private static BareZenException invalid(String field, String hint) {
        return new BareZenException(CommonErrorCode.INVALID_ARGUMENT,
                INVALID_ARGUMENT_MESSAGE, Map.of(field, hint));
    }
}