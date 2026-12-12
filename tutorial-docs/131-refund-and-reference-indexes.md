# 第 131 步：退款单号与渠道引用唯一索引

上线审计 M-4/M-5：支付意图的 `provider_reference` 与账单的
`refunded_refund_id` 都没有唯一约束，重复渠道回调或重复退款事件可能
命中错误记录（同一渠道引用落两个意图、同一退款冲正第二张账单）。

## 1. 迁移

1. payment `V10__provider_reference_unique.sql`：
   `(provider_reference) WHERE provider_reference IS NOT NULL` 唯一索引。
2. billing `V5__refunded_refund_id_unique.sql`：
   `(refunded_refund_id) WHERE refunded_refund_id IS NOT NULL` 唯一索引。
3. 迁移前检查存量重复数据（两库均为 0 行冲突）。

## 2. 验证

- 模块测试：payment 95、billing 52，0 失败。
- 容器启动 Flyway 自动执行：payment 版本 10、billing 版本 5；
  `pg_indexes` 确认两个部分唯一索引存在。

## 3. 文件

    backend/services/barezen-payment-service/src/main/resources/db/migration/V10__provider_reference_unique.sql
    backend/services/barezen-billing-service/src/main/resources/db/migration/V5__refunded_refund_id_unique.sql

## 4. 对应提交

- fix: 退款单号与渠道引用增加唯一索引
- docs: 补充退款与渠道引用索引教程
