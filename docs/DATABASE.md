# 数据库

平台为每个服务使用独立的 PostgreSQL 数据库与独立角色，服务之间不共享表。
本地由 `infrastructure/postgres/init/01-databases.sh` 初始化。

## 1. 数据库与所有者

| 数据库 | 角色 | 服务 |
|---|---|---|
| identity_db | identity_user | barezen-identity-service |
| tenant_db | tenant_user | barezen-tenant-service |
| catalog_db | catalog_user | barezen-catalog-service |
| subscription_db | subscription_user | barezen-subscription-service |
| payment_db | payment_user | barezen-payment-service |
| billing_db | billing_user | barezen-billing-service |
| usage_db | usage_user | barezen-usage-service |
| entitlement_db | entitlement_user | barezen-entitlement-service |
| webhook_db | webhook_user | barezen-webhook-service |
| notification_db | notification_user | barezen-notification-service |

初始化脚本把数据库所有权交给对应角色，保证 Flyway 可以在 public schema 建表。
网关没有数据库。

## 2. 迁移

1. 每个服务使用 Flyway，迁移文件位于 `src/main/resources/db/migration`。
2. 开发演示数据位于 `src/main/resources/db/seed`，只在 dev profile 加载。
3. 迁移文件一旦提交不再修改，变更通过新增版本完成。
4. 生产启动只执行 `db/migration`，不会加载演示账号与模板。
5. identity 的角色、权限与角色权限关联分两处：

   | 位置 | 内容 |
   |---|---|
   | `db/seed/V2__identity_seed.sql` | 开发演示账号与 `ADMIN` 角色 |
   | `db/seed/V4__rbac_seed.sql` | 开发演示权限点与 `ADMIN` 角色绑定 |
   | `db/seed/V5__payment_write_permission_seed.sql` | 开发演示 `PAYMENT.WRITE` 权限 |
   | `db/migration/V6__platform_admin_bootstrap.sql` | `PLATFORM_ADMIN` 角色、`PLATFORM.SYSTEM.READ` 权限与关联 |

   固定角色必须放在 `db/migration`：生产不加载 `db/seed`，角色若只在种子里创建，
   平台管理员无法自举，网关 `/platform-api/v1/system/services` 会一直返回 403。

## 3. 关键约束

| 表 | 约束 | 目的 |
|---|---|---|
| users | email 唯一 | 登录唯一 |
| refresh_tokens | token_hash 唯一 | 刷新令牌幂等 |
| tenants | slug 唯一 | 租户地址唯一 |
| products | (tenant_id, code) 唯一 | 目录按租户隔离，同租户编码不重复 |
| plans / prices | 组合唯一 | 套餐与价格不重复 |
| payment_intents | (tenant_id, idempotency_key) 唯一 | 支付幂等且不被其他租户抢占 |
| refunds | (tenant_id, idempotency_key) 唯一 | 退款在租户内幂等 |
| refunds | (tenant_id, payment_intent_id) 索引 | 按租户查询支付意图退款 |
| invoices | number 唯一 | 账单编号唯一 |
| invoices | (subscription_id, period_start) 唯一（部分索引） | 订阅周期只出账一次 |
| invoices | refunded_refund_id 唯一（非空部分索引） | 同一退款冲正同一账单，重复投递幂等 |
| invoice_counters | period 主键 | 期间编号串行分配，已预置 2020-2040 |
| usage_events | (meter_id, idempotency_key) 唯一 | 同一计量项幂等，不同计量项互不冲突 |
| usage_events | voided_at 为空参与聚合 | 作废事件保留但不计入用量 |
| webhook_deliveries | (endpoint_id, event_id) 唯一 | 投递幂等 |
| email_verification_tokens | token_hash 唯一 | 验证令牌一次性消费 |
| features | (tenant_id, code) 唯一 | 功能项按租户隔离 |
| customer_entitlements | (subscription_id, feature_code, period_start) 唯一（订阅非空部分索引） | 订阅权益按订阅与周期唯一 |
| customer_entitlements | (tenant_id, customer_id, feature_code, period_start) 唯一（手工授予部分索引） | 手工权益按租户、客户与周期唯一 |
| subscription_payment_references | payment_reference 主键 | 同一支付引用不能用于两个订阅的结账或续费 |
| scheduler_locks | task_name 主键 | 多实例定时任务按任务名互斥与续约 |

`scheduler_locks` 在支付、订阅、Webhook 与通知服务各自的数据库中由迁移创建，
用于定时任务租约；支付与订阅 Outbox 派发使用独立的原子认领，不占用该表。
Webhook 端点 `secret` 列由 V6 扩为 `varchar(512)`，应用签名密钥 `applications.api_secret`
列由租户服务 V7 扩为 `varchar(512)`，应用层均以 AES-256-GCM 密文（前缀 `enc:v1:`）
保存，启动时把存量明文加密回填。

## 4. 金额与时间

1. 金额统一使用最小货币单位的 `bigint`，不使用浮点数。
2. 时间统一使用 `timestamptz`，应用层使用 UTC。
3. 计费用量区间为左闭右开，避免相邻周期重复计量。

## 5. 本地操作

    docker exec -it barezen-postgres psql -U postgres -d identity_db
    docker exec -it barezen-postgres psql -U postgres -c "\l"

查看迁移历史：

    docker exec -it barezen-postgres psql -U postgres -d billing_db \
      -c "select version, description, success from flyway_schema_history order by installed_rank;"

## 6. 备份与恢复

1. 生产使用 `pg_dump --format=custom` 按库备份，并保留 WAL 归档。
2. 恢复前先停止写入，恢复后执行 Flyway validate 与健康检查。
3. 演示种子不得用于生产恢复。
4. 不在仓库内保存任何生产备份或连接串。

## 7. 已知限制

1. 本地所有库共用同一开发密码，只允许在隔离环境使用。
2. 未实现读写分离与分库分表。
3. 未实现自动归档与冷热分层。