-- 事件消息按租户与事件 ID 幂等，重复投递不会重复发信。
ALTER TABLE notification_messages
    ADD COLUMN event_id varchar(100);

CREATE UNIQUE INDEX uk_notification_messages_tenant_event
    ON notification_messages (tenant_id, event_id)
    WHERE event_id IS NOT NULL;
