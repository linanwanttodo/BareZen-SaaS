-- 开放 API 请求签名密钥。
-- 旧应用为空，继续只按 API Key 认证；轮换密钥后生成，此后该应用必须携带签名。
ALTER TABLE applications
    ADD COLUMN api_secret varchar(64);