# 第 159 步：Webhook 重试改为分钟到小时级退避

上线审计 P1（安全与通知第 2 条）：重试间隔 1/2/4/8/16 秒，五次失败约 31 秒
即 EXHAUSTED，接收方短暂故障就永久丢事件。

## 1. 修复

`WebhookRules.BACKOFF_MILLIS` 改为 30 秒、2 分、10 分、1 小时、6 小时：
覆盖接收方分钟级到小时级故障；EXHAUSTED 仍保留可人工重放的记录。

## 2. 验证

webhook 模块测试通过（重试表断言同步更新）。

## 3. 文件

    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/service/WebhookRules.java
    backend/services/barezen-webhook-service/src/test/java/com/barezen/saas/webhook/WebhookRulesTest.java

## 4. 对应提交

- fix: Webhook 重试改为分钟到小时级退避
- docs: 补充 Webhook 退避教程
