-- 应用签名密钥改为 AES-GCM 密文存储，密文长度超过原 64 字符限制。
ALTER TABLE applications
    ALTER COLUMN api_secret TYPE varchar(512);
