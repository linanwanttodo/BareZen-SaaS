-- 开发演示模板，生产环境不得加载本目录。
INSERT INTO notification_templates (id, code, channel, subject, body, created_at)
VALUES (
    '00000000-0000-0000-0000-000000000602',
    'payment-receipt',
    'EMAIL',
    '支付成功回执',
    '我们已收到您的付款，金额与币种见消息 payload。感谢使用 BareZen。',
    now()
)
ON CONFLICT (code) DO NOTHING;