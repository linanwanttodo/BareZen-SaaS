-- 端点签名密钥改为 AES-GCM 密文存储，密文长度超过原 100 字符限制。
ALTER TABLE webhook_endpoints
    ALTER COLUMN secret TYPE varchar(512);
