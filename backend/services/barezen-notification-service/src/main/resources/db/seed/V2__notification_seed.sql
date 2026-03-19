-- 开发演示模板，生产环境不得加载本目录。
INSERT INTO notification_templates (id, code, channel, subject, body, created_at)
VALUES (
    '00000000-0000-0000-0000-000000000601',
    'welcome-email',
    'EMAIL',
    '欢迎使用 BareZen',
    '欢迎使用 BareZen。这是一封纯文本欢迎邮件，用于本地开发演示。',
    now()
)
ON CONFLICT (code) DO NOTHING;