# 第 148 步：生产 SMTP 强制 STARTTLS 与证书校验

上线审计 P1（安全与通知第 4 条）：生产只开启 STARTTLS「尝试」，
服务器不广播时静默明文，且不校验服务器证书主机名。

## 1. 修复

1. 基础配置新增 `mail.smtp.starttls.required` 与
   `mail.smtp.ssl.checkserveridentity`（默认 false，便于本地无 TLS 环境）。
2. `application-prod.yml` 覆盖为强制 true：明文连接失败、证书主机名不符失败。

## 2. 验证

两个 YAML 通过解析校验；notification 模块测试全绿（配置变更不影响逻辑）。

## 3. 文件

    backend/services/barezen-notification-service/src/main/resources/application.yml
    backend/services/barezen-notification-service/src/main/resources/application-prod.yml

## 4. 对应提交

- fix: 生产 SMTP 强制 STARTTLS 并校验证书
- docs: 补充 SMTP 强制 TLS 教程
