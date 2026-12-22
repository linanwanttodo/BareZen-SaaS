-- 结账对账按 (status, expires_at, id) 做有序游标扫描，避免旧弃单阻塞后续会话。
CREATE INDEX IF NOT EXISTS idx_checkout_sessions_reconcile
    ON checkout_sessions (status, expires_at, id);
