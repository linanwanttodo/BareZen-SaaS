-- 应用操作审计：创建、轮换密钥与停用。
CREATE TABLE application_audit_logs (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL,
    application_id uuid NOT NULL,
    action varchar(30) NOT NULL,
    actor varchar(100),
    detail varchar(300),
    created_at timestamptz NOT NULL
);

CREATE INDEX idx_application_audit_app
    ON application_audit_logs (application_id, created_at);
