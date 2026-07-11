-- 支付意图增加过期时间：未在窗口内确认的意图由定时任务取消，
-- 避免长期挂起的待确认状态被无限期确认。
-- 存量行没有过期时间，规则上按「不过期」兼容；新意图创建时写入。
ALTER TABLE payment_intents ADD COLUMN expires_at timestamptz;
