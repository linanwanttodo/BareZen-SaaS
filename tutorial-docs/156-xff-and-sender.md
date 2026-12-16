# 第 156 步：XFF 取可信末跳；生产发件人必填

两项上线审计（P1 安全/运维）：

1. 网关取 `X-Forwarded-For` 最左值，追加式代理下可被客户端伪造前缀绕过限流；
2. 生产 `BAREZEN_NOTIFICATION_FROM` 默认 `no-reply@barezen.local`，
   真实 SMTP 可能拒信。

## 1. 修复

1. `resolveClientAddress` 改为取最后一跳：追加式代理把真实客户端追加在右侧，
   左侧条目可伪造；
2. 相关测试改为「伪造前缀 + 真实客户端」场景，断言取右侧值；
3. 生产 compose 的 `BAREZEN_NOTIFICATION_FROM` 改为必填（缺少时启动即失败）。

## 2. 验证

gateway 测试全绿；生产 compose `config -q` 校验通过（补充发件人后）。

## 3. 文件

    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/security/GatewayAuthFilter.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/security/GatewayAuthFilterTest.java
    infrastructure/docker-compose.prod.yml

## 4. 对应提交

- fix: XFF 取可信末跳且生产发件人必填
- docs: 补充 XFF 与发件人教程
