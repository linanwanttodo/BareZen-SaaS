-- 开发演示模板：正文使用 payload 占位符渲染金额与币种。
UPDATE notification_templates
SET body = '我们已收到您的付款：{{amountFormatted}} {{currency}}。感谢使用 BareZen。'
WHERE code = 'payment-receipt';

UPDATE notification_templates
SET body = '您的退款已处理完成：{{amountFormatted}} {{currency}}。感谢使用 BareZen。'
WHERE code = 'refund-receipt';

UPDATE notification_templates
SET body = '您的退款暂时未能完成（{{amountFormatted}} {{currency}}），我们会继续处理。如有疑问请联系支持。'
WHERE code = 'refund-failed';
