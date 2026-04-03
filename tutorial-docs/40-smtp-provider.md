# 第 40 步：SMTP 邮件渠道

本步为通知服务增加真实邮件发送能力：默认仍使用日志渠道，
配置 `provider=smtp` 后通过 `spring.mail.*` 发送正文与主题。

## 1. 本步目标

1. 抽象保持单一 `NotificationProvider`，按配置只装配一个实现。
2. SMTP 渠道使用 `JavaMailSender` 发送纯文本邮件。
3. 发送失败返回安全文案，不把提供方响应体、收件人完整地址或正文写入日志。
4. 默认渠道仍为 logging，本地无需邮件服务器即可运行。
5. 补充单元测试，不依赖真实 SMTP 服务。

## 2. 非目标

1. 不实现 HTML 模板与附件。
2. 不实现退信处理、退订与发送配额。
3. 不在本地启动邮件服务器。

## 3. 前置条件

1. 已完成第 39 步。

## 4. 新增或修改的文件

    backend/services/barezen-notification-service/
    ├── pom.xml                                        spring-boot-starter-mail
    ├── src/main/java/.../delivery/LoggingNotificationProvider.java
    ├── src/main/java/.../delivery/SmtpNotificationProvider.java
    ├── src/main/resources/application.yml             mail 与渠道配置
    └── src/test/java/.../SmtpNotificationProviderTest.java

## 5. 配置

    spring:
      mail:
        host: ${BAREZEN_SMTP_HOST:127.0.0.1}
        port: ${BAREZEN_SMTP_PORT:25}
        username: ${BAREZEN_SMTP_USERNAME:}
        password: ${BAREZEN_SMTP_PASSWORD:}
        properties:
          mail.smtp.auth: ${BAREZEN_SMTP_AUTH:false}
          mail.smtp.starttls.enable: ${BAREZEN_SMTP_STARTTLS:false}

    barezen:
      notification:
        provider: ${BAREZEN_NOTIFICATION_PROVIDER:logging}
        from: ${BAREZEN_NOTIFICATION_FROM:no-reply@barezen.local}

`provider` 只允许 `logging` 或 `smtp`。两个实现互斥装配，
同时配置多个值会导致启动失败，而不是静默选择。

## 6. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -pl backend/services/barezen-notification-service -am test

启用 SMTP：

    BAREZEN_NOTIFICATION_PROVIDER=smtp \
    BAREZEN_SMTP_HOST=smtp.example.com \
    BAREZEN_SMTP_PORT=587 \
    BAREZEN_SMTP_USERNAME=user \
    BAREZEN_SMTP_PASSWORD=secret \
    BAREZEN_SMTP_STARTTLS=true \
    java -jar backend/services/barezen-notification-service/target/*.jar

## 7. 预期输出

通知模块 30 个测试通过：

    Tests run: 30, Failures: 0, Errors: 0, Skipped: 0

其中 `SmtpNotificationProviderTest` 2 个，覆盖发送成功与失败安全文案。

## 8. 设计取舍

1. 使用条件装配而不是运行时分支，配置错误在启动阶段暴露。
2. 纯文本发送，避免模板注入与 HTML 转义问题。
3. 失败只记录模板编码，收件人仍按掩码规则处理。
4. 保持 `NotificationProvider` 接口不变，现有消息状态机与重试逻辑无需修改。

## 9. 已知限制

1. 未实现 HTML、附件与多语言模板。
2. 未处理 SMTP 退信与退订。
3. 发送失败只写入消息记录，需要人工重试。
4. 未提供管理端的渠道配置界面，仍通过环境变量配置。

## 对应提交

    feat: 增加 SMTP 邮件渠道
    ece42de
