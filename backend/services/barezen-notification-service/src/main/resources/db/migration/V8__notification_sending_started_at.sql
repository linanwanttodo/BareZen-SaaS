-- 记录真正开始发送的时间，SENDING 回收按该时间判定，避免把旧消息的在途发送误判为超时。
ALTER TABLE notification_messages
    ADD COLUMN sending_started_at timestamptz;
