# 第 129 步：权益唯一索引改为手工维度部分索引

上线审计 P0-9：V6 建立的全量唯一索引
`(tenant_id, customer_id, feature_code, period_start)` 不区分订阅维度，
同一客户两个订阅在同一功能、同一周期起点会触发唯一键冲突，授予进入死信，
与 V4「按订阅隔离授予与撤销」的设计矛盾。

## 1. 迁移

新增 `V8__entitlement_manual_only_unique.sql`：

1. 删除 V6 的全量唯一索引；
2. 重建同名索引，附加 `WHERE subscription_id IS NULL`，只约束手工授予；
3. 订阅维度继续由 V4 的
   `(subscription_id, feature_code, period_start) WHERE subscription_id IS NOT NULL`
   保证唯一。

## 2. 验证

模块测试：

    ./mvnw -o -B -pl backend/services/barezen-entitlement-service test

结果：54 个测试，0 失败，BUILD SUCCESS。

数据库语义验证（本地 entitlement_db）：

| 场景 | 结果 |
|---|---|
| 同客户两个订阅、同功能、同周期起点 | 两行都插入成功 |
| 同租户同客户手工授予重复（同功能同周期） | 唯一键冲突被拒绝 |
| 清理验证数据 | 已删除 |

迁移应用方式与生产一致：容器启动由 Flyway 自动执行 V8。

## 3. 文件

    backend/services/barezen-entitlement-service/src/main/resources/db/migration/V8__entitlement_manual_only_unique.sql

## 4. 对应提交

- fix: 权益唯一索引只约束手工授予
- docs: 补充权益索引迁移教程
