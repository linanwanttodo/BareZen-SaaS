-- 开发演示模板，生产环境不得加载本目录。
INSERT INTO notification_templates (id, code, channel, subject, body, created_at)
VALUES (
    '00000000-0000-0000-0000-000000000604',
    'refund-failed',
    'EMAIL',
    '退款处理失败',
    '您的退款暂时未能完成，我们会继续处理。如有疑问请联系支持。',
    now()
)
ON CONFLICT (code) DO NOTHING;
