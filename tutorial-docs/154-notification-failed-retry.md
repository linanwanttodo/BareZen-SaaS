# 第 154 步：通知发送失败自动重试

上线审计 P1（安全与通知第 3 条）：SMTP 短暂故障时消息直接置 FAILED 并被 ack，
不会自动重投，支付/退款回执永久丢失。

## 1. 修复

1. 迁移 `V11__notification_retry.sql`：消息表增加 `attempts` 与 `next_retry_at`；
2. 发送失败（渠道返回失败或异常）后安排重试：指数退避 60 秒起、
   封顶 30 分钟，最多 5 次；
3. 回收调度器每轮除回收 SENDING 外，重试到期且未达上限的 FAILED 消息；
4. 仍有发送前抢占（claimForSending），并发只有一个实例发送。

## 2. 验证

notification 模块测试全绿（实体与仓储变更、既有消息流不受影响）。

## 3. 文件

    backend/services/barezen-notification-service/src/main/resources/db/migration/V11__notification_retry.sql
    backend/services/barezen-notification-service/src/main/java/com/barezen/saas/notification/message/NotificationMessageEntity.java
    backend/services/barezen-notification-service/src/main/java/com/barezen/saas/notification/message/NotificationMessageRepository.java
    backend/services/barezen-notification-service/src/main/java/com/barezen/saas/notification/service/NotificationService.java
    backend/services/barezen-notification-service/src/main/java/com/barezen/saas/notification/messaging/NotificationRecoveryScheduler.java

## 4. 对应提交

- fix: 通知发送失败自动重试
- docs: 补充通知重试教程
