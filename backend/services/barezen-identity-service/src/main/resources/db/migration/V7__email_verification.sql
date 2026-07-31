-- 邮箱验证令牌：只保存 SHA-256 哈希，一次性消费。
-- IF NOT EXISTS 兼容测试中由 JPA 先建表的场景；
-- 时间列使用全拼 timestamp with time zone，H2 不支持 timestamptz 缩写。
CREATE TABLE IF NOT EXISTS email_verification_tokens (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL REFERENCES users (id),
    token_hash varchar(64) NOT NULL UNIQUE,
    expires_at timestamp with time zone NOT NULL,
    consumed_at timestamp with time zone,
    created_at timestamp with time zone NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_email_verification_tokens_user
    ON email_verification_tokens (user_id, created_at);