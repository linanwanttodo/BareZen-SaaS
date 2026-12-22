# 第 175 步：结账对账改为游标分页并关闭超窗弃单

审计 A-028：`reconcilePaidSessions` 只取最早的一页 50 条已过期 OPEN 会话，
并且只有本轮 `completed > 0` 才递归翻页。结账会话过期后没有清理路径，一旦
7 天窗口内累计超过 50 个关闭页面未支付的弃单，最旧的 50 条会永远占住首屏，
排在后面“已支付但未完成”的会话永远拿不到订阅。

## 1. 修复

1. 仓储查询改为 `(expires_at, id)` 有序游标：`findExpiredOpenSessionsAfter`
   接收上一次的 `expiresAt` 与 `id`，按升序取下一页，避免同一时间的多条
   会话被跳过或重复。
2. `CheckoutService.reconcilePaidSessions` 改为循环翻页直到本轮不足 50 条；
   每处理一条就推进游标（失败也推进，下一轮从头重试），不再依赖“本轮有完成”。
3. 对账开始时先调用 `expireOldOpenCheckoutSessions`：把 `expiresAt` 早于 7 天
   对账窗口的 OPEN 会话改为 EXPIRED。窗口内的会话保持 OPEN，仍在等待可能的
   迟到支付成功回调。
4. 迁移 `V13__checkout_session_reconcile.sql` 增加
   `(status, expires_at, id)` 复合索引支撑游标扫描。

## 2. 测试

1. `CheckoutReconciliationTest` 新增用例：第一页 50 条全是未支付弃单，
   第二页才有已支付会话，仍能完成订阅；验证调用过超窗关闭方法。
2. 新增 `CheckoutSessionCursorTest`（H2 真 JPA 查询）：
   - 每次取 1 条游标翻页能遍历全部过期 OPEN 会话，包含 `expiresAt` 相同的
     两条，不重复不遗漏；
   - 只把超出窗口的 OPEN 关闭为 EXPIRED，窗口内的 OPEN 和已完成会话不受影响。

## 3. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/services/barezen-subscription-service test

subscription 84 个测试全部通过。另在 PostgreSQL 16 容器按顺序执行全部 12 个
迁移脚本成功，`idx_checkout_sessions_reconcile` 索引存在。

## 4. 文件

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/CheckoutService.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/SubscriptionService.java
    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/checkout/CheckoutSessionRepository.java
    backend/services/barezen-subscription-service/src/main/resources/db/migration/V13__checkout_session_reconcile.sql
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/service/CheckoutReconciliationTest.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/CheckoutSessionCursorTest.java

## 5. 对应提交

- fix: 结账对账改为游标分页并关闭超窗弃单
