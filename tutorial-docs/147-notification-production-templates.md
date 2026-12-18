# 第 147 步：生产库自举通知模板

上线审计 P0-7：支付回执、退款回执、退款失败与欢迎邮件模板只在 seed，
prod 只加载 migration，事件消费因找不到模板被直接 ack，邮件永久丢失。

## 1. 迁移

新增 `V10__notification_production_templates.sql`：

1. 合并四个必需模板（welcome-email、payment-receipt、refund-receipt、
   refund-failed），全部 `ON CONFLICT (code) DO NOTHING`；
2. 带上 V7 对 refund-failed 正文的最终修正；
3. 不创建消息或日志数据。

## 2. 验证

在 dev 库执行迁移：模板正文更新 1 条，其余幂等；四类模板计数为 4。
生产空库由 Flyway 启动时自动执行。

## 3. 文件

    backend/services/barezen-notification-service/src/main/resources/db/migration/V10__notification_production_templates.sql

## 4. 对应提交

- fix: 生产库自举通知模板
- docs: 补充通知模板自举教程
