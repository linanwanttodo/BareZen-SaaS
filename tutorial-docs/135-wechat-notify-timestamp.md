# 第 135 步：微信支付通知校验时间戳窗口

上线审计 P1（资金与账单第 5 条）：微信回调只验签，不校验
`Wechatpay-Timestamp`，旧通知可被重放。

## 1. 修复

`WechatProvider.parseNotify` 在验签前校验时间戳：与当前时间相差超过
300 秒（或不是整数）直接拒绝并告警。窗口常量 `NOTIFY_WINDOW_SECONDS`，
判断逻辑抽成包内静态方法便于单测。

## 2. 验证

- 新增 `WechatProviderTimestampTest`：窗口内（±300s）接受、超窗拒绝、
  非法值拒绝。
- 既有回调解密用例的时间戳改为当前时间，避免被新窗口拒绝。
- payment 模块测试全绿。

## 3. 文件

    backend/services/barezen-payment-service/src/main/java/com/barezen/saas/payment/provider/WechatProvider.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/provider/WechatProviderTimestampTest.java
    backend/services/barezen-payment-service/src/test/java/com/barezen/saas/payment/provider/ChannelProviderTest.java

## 4. 对应提交

- fix: 微信通知校验时间戳窗口
- docs: 补充微信通知时间戳教程
