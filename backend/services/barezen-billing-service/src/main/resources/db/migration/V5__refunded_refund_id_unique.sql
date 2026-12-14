-- 冲正幂等列：同一退款单号只能冲正一张账单，重复投递不会改第二张。
-- 允许 NULL，非空值唯一。
CREATE UNIQUE INDEX uk_invoices_refunded_refund_id
    ON invoices (refunded_refund_id)
    WHERE refunded_refund_id IS NOT NULL;
