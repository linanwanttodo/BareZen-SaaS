# 第 41 步：订阅创建自动生成账单

本步让账单服务消费订阅创建事件，按目录价格生成首期账单并立即定稿，
账单编号、金额与周期不再依赖人工录入。

## 1. 本步目标

1. 订阅创建事件进入账单服务独立队列。
2. 按 `planId` 与 `priceId` 查询目录，金额与币种以目录为准。
3. 同一订阅同一周期只生成一张账单，重复事件返回已有账单。
4. 账单自动添加明细、定稿并生成正式编号。
5. 目录不可用或商品停用时跳过并记录日志，不生成错误金额。

## 2. 非目标

1. 不实现续费账单，续费需要新的结账会话。
2. 不实现按用量计费与阶梯价。
3. 不实现自动扣款与催收。
4. 不实现账单 PDF 与邮件附件。

## 3. 前置条件

1. 已完成第 40 步。
2. 账单库已执行 V2 迁移（订阅周期唯一索引）。

## 4. 新增或修改的文件

    backend/services/barezen-billing-service/
    ├── pom.xml                                        common-messaging 与 amqp
    ├── src/main/java/.../client/CatalogClient.java
    ├── src/main/java/.../client/CatalogCheckoutDetail.java
    ├── src/main/java/.../client/CatalogClientConfiguration.java
    ├── src/main/java/.../service/SubscriptionInvoiceCommand.java
    ├── src/main/java/.../service/SubscriptionInvoiceService.java
    ├── src/main/java/.../messaging/BillingMessagingConfiguration.java
    ├── src/main/java/.../messaging/SubscriptionCreatedListener.java
    ├── src/main/java/.../invoice/InvoiceRepository.java
    ├── src/main/resources/db/migration/V2__billing_subscription_invoice.sql
    ├── src/main/resources/application.yml
    └── src/test/java/.../SubscriptionInvoiceServiceTest.java

    infrastructure/docker-compose.yml                        Rabbit 与目录地址

## 5. 处理流程

1. 消费 `subscription.subscription.created`，解析租户、客户、订阅、套餐、价格与周期。
2. 查询账单库是否已有该订阅该周期的账单，有则直接返回。
3. 调用目录 `checkout-detail` 获取套餐名称、金额与币种。
4. 商品停用或目录不可用时跳过。
5. 创建草稿账单，到期日取周期开始后 7 天且不超过周期结束。
6. 添加一条明细，数量 1，单价取目录价格。
7. 定稿并生成 `INV-YYYYMM-XXXXXX` 编号。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-billing-service -am test

    cd infrastructure
    docker compose --profile infra --profile backend up -d --build billing-service

## 7. 预期输出

账单模块 33 个测试通过：

    Tests run: 33, Failures: 0, Errors: 0, Skipped: 0

其中 `SubscriptionInvoiceServiceTest` 4 个，覆盖生成、重复周期、停用与目录不可用。

手工验证：

1. 完成一次托管结账。
2. 查询 `GET /admin-api/v1/billing/invoices?customerId=...`。
3. 出现一张 `OPEN` 账单，金额等于目录价格，包含一条明细。

## 8. 设计取舍

1. 金额只来自目录，事件中的金额字段不参与账单计算，避免事件被篡改。
2. 同一订阅周期唯一索引作为最终幂等保障，查询只是快速路径。
3. 账单立即定稿，符合订阅制预付场景；需要人工调整时先作废再重新生成。
4. 目录不可用时不生成 0 元账单，宁可缺失等待人工补开。

## 9. 已知限制

1. 首期账单会随支付成功标记为已付款；续费账单见第 45 步。
2. 期间计数器已预置到 2040-12；范围外首次出账仍可能发生唯一键冲突。
3. 未实现税额、折扣与优惠券。
4. 未实现按用量出账与阶梯定价。

## 对应提交

    feat: 订阅创建自动生成账单
    05041d2
