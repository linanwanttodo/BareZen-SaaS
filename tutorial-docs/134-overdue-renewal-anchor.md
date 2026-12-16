# 第 134 步：逾期续费同步计费锚点

上线审计 P1（资金与账单第 4 条）：逾期续费从当天起算新周期，但没有更新
`billingAnchorDay`；后续提前续费会沿用过期锚点，可能生成异常长度周期。

## 1. 修复

`SubscriptionService.renewSubscription` 的逾期分支：

1. 以当天日号重新计算锚点（UTC，与周期推算一致）；
2. 写入订阅后再保存，后续提前续费按新锚点推算。

提前续费分支保持原锚点不变（继续对齐起订日）。

## 2. 验证

订阅服务测试全绿。新增用例：把订阅周期改成已过期、锚点改为 31 后调用续费，
断言返回 200 且库中锚点等于当天日号（UTC）。

## 3. 文件

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/service/SubscriptionService.java
    backend/services/barezen-subscription-service/src/test/java/com/barezen/saas/subscription/SubscriptionApiTest.java

## 4. 对应提交

- fix: 逾期续费同步计费锚点
- docs: 补充逾期续费锚点教程
