-- 通知服务基础表：模板与消息。
-- 租户只按 ID 引用，不建立跨库外键。
CREATE TABLE notification_templates (
    id uuid PRIMARY KEY,
    code varchar(50) NOT NULL UNIQUE,
    channel varchar(20) NOT NULL,
    subject varchar(200) NOT NULL,
    body text NOT NULL,
    created_at timestamptz NOT NULL
);

CREATE TABLE notification_messages (
    id uuid PRIMARY KEY,
    tenant_id uuid NOT NULL,
    recipient varchar(320) NOT NULL,
    template_code varchar(50) NOT NULL,
    payload text,
    status varchar(20) NOT NULL,
    last_error varchar(300),
    created_at timestamptz NOT NULL,
    sent_at timestamptz
);

CREATE INDEX idx_notification_messages_tenant_created
    ON notification_messages (tenant_id, created_at);

CREATE INDEX idx_notification_messages_status
    ON notification_messages (status);