# 第 38 步：支付回执通知

本步让通知服务消费支付成功事件：按客户 ID 从订阅服务读取邮箱，
使用 `payment-receipt` 模板登记并发送回执，不需要管理后台手动触发。

## 1. 本步目标

1. 订阅 `payment.intent.succeeded`，按事件租户与客户定位收件人。
2. 收件人必须属于事件所在租户，跨租户客户直接跳过。
3. 模板未配置时记录日志并跳过，不阻塞事件消费。
4. 消息登记后立即发送，发送结果写入消息记录。
5. 事件格式错误进入死信队列；业务跳过正常确认。

## 2. 非目标

1. 不实现模板变量渲染，payload 作为不透明 JSON 保存。
2. 不实现退订、频率限制与多语言。
3. 不接入真实邮件渠道，仍使用日志渠道。

## 3. 前置条件

1. 已完成第 37 步。
2. 通知服务的 dev 种子已加载 `payment-receipt` 模板。

## 4. 新增或修改的文件

    backend/services/barezen-notification-service/
    ├── src/main/java/.../client/CustomerClient.java
    ├── src/main/java/.../client/CustomerContact.java
    ├── src/main/java/.../client/CustomerClientConfiguration.java
    ├── src/main/java/.../messaging/NotificationMessagingConfiguration.java
    ├── src/main/java/.../messaging/PaymentSucceededNotificationListener.java
    ├── src/main/java/.../service/PaymentReceiptService.java
    ├── src/main/java/.../service/NotificationService.java    hasTemplate
    ├── src/main/resources/db/seed/V3__notification_receipt_seed.sql
    ├── src/main/resources/application.yml
    └── src/test/java/.../NotificationEventTest.java

    infrastructure/docker-compose.yml                         订阅服务地址

## 5. 处理流程

1. 监听器解析 Envelope，只处理支付成功事件。
2. 从事件读取 `tenantId` 与 `data.customerId`。
3. 调用订阅服务 `GET /internal-api/v1/subscriptions/customers/{id}` 读取邮箱。
4. 校验客户租户与事件租户一致。
5. 检查 `payment-receipt` 模板是否存在。
6. 登记消息并立即发送；发送使用消息表的原子抢占，避免并发重复。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-notification-service -am test

    cd infrastructure
    docker compose --profile infra --profile backend up -d --build notification-service

## 7. 预期输出

通知模块 28 个测试通过：

    Tests run: 28, Failures: 0, Errors: 0, Skipped: 0

其中 `NotificationEventTest` 3 个，覆盖正常发送、模板缺失与跨租户跳过。

手工验证：

1. 完成一次托管结账支付。
2. 查询 `GET /admin-api/v1/notifications/messages?tenantId=...`。
3. 出现一条 `payment-receipt` 消息，状态 `SENT`，payload 含支付意图、金额与币种。

## 8. 设计取舍

1. 通知服务不保存客户数据，每次按 ID 实时读取，避免复制敏感信息。
2. 客户不存在或模板缺失属于不可恢复的业务跳过，记录日志后确认消息，
   不进入死信队列，避免无意义重投。
3. 依赖服务不可用时读取客户会返回空，当前按跳过处理；后续可改为抛出可重试异常。
4. 使用事件里的租户 ID 双重校验，防止客户 ID 被错误引用到其他租户。

## 9. 已知限制

1. 仍为日志渠道，生产需要接入 SMTP 或短信提供方。
2. 只覆盖支付成功，退款、订阅取消与账单到期尚未发送通知。
3. 客户查询失败不会重试，可能丢失一次回执。
4. 模板正文不渲染 payload，收件人看到的是固定文案。

## 对应提交

    feat: 消费支付事件并发送回执通知
    eaa92ff
