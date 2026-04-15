-- 开发者应用 API Key：只保存哈希与前缀，明文只在创建时返回一次。
ALTER TABLE applications
    ADD COLUMN api_key_prefix varchar(16),
    ADD COLUMN api_key_hash varchar(64);

CREATE UNIQUE INDEX uk_applications_api_key_hash
    ON applications (api_key_hash)
    WHERE api_key_hash IS NOT NULL;
