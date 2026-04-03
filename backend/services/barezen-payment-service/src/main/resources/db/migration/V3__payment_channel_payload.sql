-- 渠道跳转或二维码数据，只保存客户端展示所需的最小内容。
ALTER TABLE payment_intents
    ADD COLUMN client_payload text;
