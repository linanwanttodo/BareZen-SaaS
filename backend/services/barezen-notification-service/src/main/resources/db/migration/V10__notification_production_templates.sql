-- 生产必需通知模板：欢迎、支付回执、退款回执、退款失败。
-- 与开发种子内容一致且带冲突保护；不覆盖人工修改（V7 的正文修正除外）。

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

INSERT INTO notification_templates (id, code, channel, subject, body, created_at)
VALUES (
    '00000000-0000-0000-0000-000000000603',
    'refund-receipt',
    'EMAIL',
    '退款成功回执',
    '您的退款已处理完成，金额与币种见消息 payload。感谢使用 BareZen。',
    now()
)
ON CONFLICT (code) DO NOTHING;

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

UPDATE notification_templates
SET body = '我们已收到您的付款：{{amountFormatted}} {{currency}}。感谢使用 BareZen。'
WHERE code = 'payment-receipt';

UPDATE notification_templates
SET body = '您的退款已处理完成：{{amountFormatted}} {{currency}}。感谢使用 BareZen。'
WHERE code = 'refund-receipt';

UPDATE notification_templates
SET body = '您的退款暂时未能完成（{{amountFormatted}} {{currency}}），我们会继续处理。如有疑问请联系支持。'
WHERE code = 'refund-failed';
