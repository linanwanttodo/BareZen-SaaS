# 第 45 步：订阅续费与续费账单

本步实现订阅续费：管理员或后续结账流程提交支付凭据后，周期按原长度顺延，
状态恢复为 ACTIVE，并发布续费事件；账单服务为续费周期生成已付款账单。

## 1. 本步目标

1. 新增 `POST /admin-api/v1/subscriptions/subscriptions/{id}/renew`。
2. 只有 ACTIVE 或 PAST_DUE 订阅可以续费。
3. 新周期起点为原周期结束时间；已逾期时从当前时间开始。
4. 周期长度沿用上一周期，状态恢复为 ACTIVE，清除周期末取消标记。
5. 发布 `subscription.subscription.renewed`，账单服务生成并标记已付款账单。
6. 管理后台订阅页支持续费操作与支付凭据输入。

## 2. 非目标

1. 不实现自动扣款与重试扣款。
2. 不实现价格变更后的续费差价。
3. 不实现按比例退款与降级。

## 3. 前置条件

1. 已完成第 44 步。
2. 账单服务消费队列已改为 `subscription-invoices`，订阅 `subscription.subscription.*`。

## 4. 新增或修改的文件

    backend/services/barezen-subscription-service/
    ├── src/main/java/.../web/RenewSubscriptionRequest.java
    ├── src/main/java/.../web/InternalSubscriptionController.java
    ├── src/main/java/.../service/SubscriptionService.java
    ├── src/main/java/.../subscription/SubscriptionEventType.java
    ├── src/main/java/.../messaging/SubscriptionEventPublisher.java
    └── src/test/java/.../SubscriptionApiTest.java

    backend/services/barezen-billing-service/
    ├── src/main/java/.../service/SubscriptionInvoiceService.java   账单标记已付款
    ├── src/main/java/.../messaging/SubscriptionInvoiceListener.java
    └── src/main/java/.../messaging/BillingMessagingConfiguration.java

    frontend/
    ├── packages/api-client/src/index.ts                     renewSubscription
    └── apps/admin-console/src/pages/SubscriptionsPage.vue   续费操作

## 5. 接口

    POST /admin-api/v1/subscriptions/subscriptions/{id}/renew
    {"paymentReference":"pay_renew_001"}

成功返回新的周期与 ACTIVE 状态；已取消订阅返回 409。

## 6. 处理流程

1. 锁定订阅行，校验状态与支付凭据。
2. 新周期起点取原周期结束；若已逾期则取当前时间。
3. 新周期终点为起点加原周期长度。
4. 更新状态、清除取消标记、记录 RENEWED 事件。
5. Outbox 发布续费事件。
6. 账单服务按新周期生成账单，定稿后登记为已付款。

## 7. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-subscription-service,backend/services/barezen-billing-service -am test

    cd frontend
    pnpm --filter @barezen/admin-console build

## 8. 预期输出

订阅 33 个测试、账单 33 个测试通过。

手工验证：

1. 在管理后台按邮箱查询订阅。
2. 填写支付凭据后点击「续费」。
3. 当前周期顺延一个原周期长度，状态为生效中。
4. 账单列表出现新周期账单，状态为已付款。

## 9. 设计取舍

1. 续费只延长周期，不修改套餐与价格；升级需要新的结账会话。
2. 支付凭据由调用方提供，服务不主动扣款，保持与手工支付渠道一致。
3. 逾期续费从当前时间开始，避免把逾期区间计入新周期。
4. 续费账单直接标记已付款，因为续费以支付成功为前提。

## 10. 已知限制

1. 未实现自动扣款与失败重试。
2. 未实现价格变更、折扣与按比例计算。
3. 续费没有独立结账页面，管理端需手动提交支付凭据。
4. 续费事件只被账单服务消费，未触发通知或 Webhook 模板。

## 对应提交

    feat: 实现订阅续费与续费账单
    0a3fe33
