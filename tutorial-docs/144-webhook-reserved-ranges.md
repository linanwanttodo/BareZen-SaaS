# 第 144 步：Webhook 拒绝保留网段与云元数据地址

上线审计 P1（安全与通知第 1 条）：出站地址校验只依赖 JDK 私网判断，
漏掉 100.64/10（含云元数据 100.100.100.200）、192.0.0.0/24、198.18/15、
240/4 与 0.0.0.0/8。

## 1. 修复

`HttpWebhookSender` 的地址判断提升为包内静态方法并补齐保留网段：

1. JDK 内置判断（任意/回环/链路本地/站点本地/组播）保留；
2. IPv4 显式拒绝 0/8、100.64/10、192.0.0/24、198.18/15、240/4；
3. IPv6 继续拒绝 fc00::/7。

## 2. 验证

新增用例：100.64.0.1、100.100.100.200、192.0.0.1、198.18.0.1、240.0.0.1、
0.0.0.1、回环、10/8、172.16/12、192.168/16 全部拒绝；8.8.8.8、1.1.1.1、
203.0.113.1 放行。webhook 模块测试全绿。

## 3. 文件

    backend/services/barezen-webhook-service/src/main/java/com/barezen/saas/webhook/delivery/HttpWebhookSender.java
    backend/services/barezen-webhook-service/src/test/java/com/barezen/saas/webhook/delivery/HttpWebhookAddressTest.java

## 4. 对应提交

- fix: Webhook 拒绝保留网段与元数据地址
- docs: 补充 Webhook 地址校验教程
