-- 邮箱验证模板进入生产迁移，不依赖开发种子。
INSERT INTO notification_templates (id, code, channel, subject, body, created_at)
VALUES (
    '00000000-0000-0000-0000-000000000605',
    'identity-email-verification',
    'EMAIL',
    '验证您的 BareZen 邮箱',
    '您好，{{displayName}}。请打开以下链接完成邮箱验证：{{verifyUrl}}（24 小时内有效）',
    now()
)
ON CONFLICT (code) DO NOTHING;