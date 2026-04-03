# 第 28 步：支付意图与退款

本步实现支付服务：支付意图、确认、退款与成功事件。

## 1. 本步目标

1. payment_db 建立 payment_intents 与 refunds 两张表。
2. 提供支付意图创建、查询、确认与退款接口，支持幂等键。
3. 通过渠道抽象提供 manual 本地实现，生产可替换为真实渠道。
4. 支付成功后发布事件到 barezen.events，事件发布失败不回滚支付结果。

## 2. 非目标

1. 不接入 Stripe 等真实渠道，不保存卡号、CVV 或支付凭证。
2. 不实现部分确认、异步回调、拒付与对账。
3. 不实现 Outbox 表，事件发布失败由后续 Outbox 补偿。
4. 不跨服务读取订阅或客户表。

## 3. 前置条件

1. 已完成第 27 步。
2. payment_db 所有者是 payment_user。
3. RabbitMQ 可用时事件会发布；测试中关闭事件。

## 4. 新增或修改的文件

    backend/services/barezen-payment-service/
    ├── pom.xml                                     补充 Spring Data JPA
    ├── src/main/java/.../intent/                   支付意图实体、状态、仓库
    ├── src/main/java/.../refund/                   退款实体与仓库
    ├── src/main/java/.../provider/                 渠道接口与 manual 实现
    ├── src/main/java/.../service/                  规则与业务服务
    ├── src/main/java/.../messaging/                事件发布
    ├── src/main/java/.../web/                      内部接口与视图
    ├── src/main/resources/db/migration/V1__payment_schema.sql
    ├── src/main/resources/application.yml
    ├── src/main/resources/application-prod.yml
    └── src/test/java/.../PaymentApiTest.java       真实端口接口测试

## 5. 执行命令

### 5.1 表结构

    payment_intents(id, tenant_id, customer_id, subscription_id, amount, currency,
                    status, provider, provider_reference, description,
                    idempotency_key unique, created_at, updated_at)
    refunds(id, payment_intent_id, amount, status, reason,
            idempotency_key unique, created_at)

### 5.2 接口

    POST /internal-api/v1/payments/intents
    GET  /internal-api/v1/payments/intents/{id}
    GET  /internal-api/v1/payments/intents?idempotencyKey=...
    GET  /internal-api/v1/payments/intents?customerId=...
    POST /internal-api/v1/payments/intents/{id}/confirm
    POST /internal-api/v1/payments/intents/{id}/refunds
    GET  /internal-api/v1/payments/refunds/{id}

同一幂等键重复创建返回已有支付意图；退款累计金额不能超过原金额；
全额退款后意图状态为 REFUNDED。

### 5.3 事件

确认成功后发送 EventEnvelope：

    eventType: payment.intent.succeeded
    version: 1
    data: paymentIntentId, tenantId, customerId, subscriptionId, amount, currency

`barezen.payment.events-enabled=false` 可关闭发布；发布在事务提交后执行，
失败只记录日志，不影响支付状态。

### 5.4 构建与验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-payment-service -am test
    ./mvnw verify
    bash scripts/up.sh

    curl -s http://127.0.0.1:8080/admin-api/v1/payments/intents?customerId=00000000-0000-0000-0000-000000000211

## 6. 预期输出

    Tests run: 21, Failures: 0, Errors: 0, Skipped: 0
    BUILD SUCCESS

payment_db 出现 flyway_schema_history、payment_intents、refunds；
创建支付后状态 REQUIRES_CONFIRMATION，确认后 SUCCEEDED，退款按累计金额更新。

## 7. 验证命令

    docker exec barezen-postgres psql -U postgres -d payment_db -c '\dt'

## 8. 常见问题

**确认返回状态非法。**
只有 REQUIRES_CONFIRMATION 可以确认；重复确认返回 400。

**退款金额超额。**
累计退款不得超过原支付金额，服务端按历史退款累加校验。

**没有收到支付事件。**
确认 barezen.payment.events-enabled 为 true，且 RabbitMQ 连接正常；
发布失败只记录日志，不会回滚支付。

## 9. 提交说明

    提交说明：feat: 实现支付意图与退款业务
    查看提交：git log -1 --format='%H %s'

## 对应提交

    feat: 实现支付意图与退款业务
    53c78c0
