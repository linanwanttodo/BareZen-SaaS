# 第 195 步：支付意图与退款按资源归属校验租户

审计 A-024：支付服务只在按 ID 查询支付意图时做了租户归属校验，创建支付意图、
按客户分页查询、按 ID 发起/同步/确认/取消/退款，以及查询与重试退款都没有校验
目标资源所属租户，持有支付权限的非成员可跨租户读写和退款。

## 1. 改动

1. `ResourceTenantGuard` 增加 `hasAccess(tenantId)` 非抛异常判断；`requireAccess`
   复用它，保持无请求上下文、内部调用与管理员放行的原有规则。
2. `RefundView`（后端与前端共享类型）补充 `tenantId`，退款资源可以直接做归属校验。
3. `InternalPaymentController` 补充守卫，均在调用业务写操作前执行：
   - 创建支付意图校验请求体 `tenantId`；
   - 按 ID 查询/发起/同步/确认/取消/退款/关联订阅/占用续费前先读取意图租户并校验；
   - 查询与重试退款前读取退款租户并校验；
   - 按客户分页查询支付意图时过滤调用者无权访问的租户记录，并在发生过滤时
     以可见条数返回 `X-Total-Count`。
4. 新增 `PaymentTenantIsolationTest`（H2 真实端口，开启租户校验并注入测试成员
   解析器），覆盖：非成员创建意图被拒且不落库、成员可创建、非成员不能读/退款意图、
   非成员不能读/重试退款、成员可读、列表按租户过滤、平台管理员放行。

## 2. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/platform/barezen-common-web,backend/services/barezen-payment-service test

    export PATH=/home/lin/.nvm/versions/node/v24.15.0/bin:$PATH
    cd frontend && pnpm -r typecheck

结果：common-web 50 个测试、payment 114 个测试通过；前端全部工作区类型检查通过。

## 3. 文件

    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/security/ResourceTenantGuard.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/web/RefundView.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/service/PaymentService.java
    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/web/InternalPaymentController.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/PaymentTenantIsolationTest.java
    frontend/packages/shared-types/src/index.ts

## 4. 对应提交

- fix: 支付意图与退款按资源归属校验租户
