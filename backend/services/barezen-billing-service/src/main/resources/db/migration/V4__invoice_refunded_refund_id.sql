-- 账单冲正记录退款单号：同一退款事件重复投递时按此列幂等，
-- 不再把第二张同额已付款账单误标为已退款。
ALTER TABLE invoices ADD COLUMN refunded_refund_id uuid;
