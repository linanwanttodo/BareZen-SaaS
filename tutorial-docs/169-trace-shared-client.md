# 第 169 步：traceparent 透传抽成公共组件

承接第 164 步：只有订阅服务的客户端透传 trace，其余内部调用仍断开。

## 1. 修复

1. common-web 新增 `TracePropagationInterceptor`：从 MDC 写
   `traceparent` 与 `X-Request-Id`；
2. 账单（目录客户端）、通知（客户客户端）、租户（身份客户端）、
   身份（验证邮件通知）四个内部客户端接入；
3. 生产与 dev 均已开启 trust-incoming，链路保持连续。

## 2. 验证

common-web、billing、notification、tenant、identity 模块测试全绿。

## 3. 文件

    backend/platform/barezen-common-web/src/main/java/com/barezen/saas/common/web/TracePropagationInterceptor.java
    backend/services/barezen-billing-service/src/main/java/com/barezen/saas/billing/client/CatalogClientConfiguration.java
    backend/services/barezen-notification-service/src/main/java/com/barezen/saas/notification/client/CustomerClientConfiguration.java
    backend/services/barezen-tenant-service/src/main/java/com/barezen/saas/tenant/client/IdentityUserClientConfiguration.java
    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/auth/NotificationVerificationNotifier.java

## 4. 对应提交

- fix: traceparent 透传抽成公共组件
