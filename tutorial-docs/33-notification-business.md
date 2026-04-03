# 第 33 步：通知模板与消息

本步实现通知服务：模板、消息、发送与失败重发。

## 1. 本步目标

1. notification_db 建立 notification_templates 与 notification_messages。
2. 提供模板创建/查询、消息创建、发送与状态记录。
3. 发送通过渠道抽象完成；本地 logging 渠道只记录掩码后的收件人。
4. 已发送消息不能重复发送，失败消息可以重发。

## 2. 非目标

1. 不接入真实邮件、短信或推送服务。
2. 不实现模板变量渲染与多语言。
3. 不实现批量发送、退订与送达回执。
4. 不跨服务读取客户或事件数据。

## 3. 前置条件

1. 已完成第 32 步。
2. notification_db 所有者是 notification_user。

## 4. 新增或修改的文件

    backend/services/barezen-notification-service/
    ├── pom.xml                                     补充 Spring Data JPA
    ├── src/main/java/.../template/                 模板实体与仓库
    ├── src/main/java/.../message/                  消息实体与仓库
    ├── src/main/java/.../delivery/                 发送接口与 logging 实现
    ├── src/main/java/.../service/                  规则与业务服务
    ├── src/main/java/.../web/                      内部接口与视图
    ├── src/main/resources/db/migration/V1__notification_schema.sql
    ├── src/main/resources/db/seed/V2__notification_seed.sql
    ├── src/main/resources/application.yml
    ├── src/main/resources/application-prod.yml
    └── src/test/java/.../NotificationApiTest.java  真实端口接口测试

## 5. 执行命令

### 5.1 表结构

    notification_templates(id, code unique, channel, subject, body, created_at)
    notification_messages(id, tenant_id, recipient, template_code, payload,
                          status, last_error, created_at, sent_at)

### 5.2 接口

    POST /internal-api/v1/notifications/templates
    GET  /internal-api/v1/notifications/templates
    GET  /internal-api/v1/notifications/templates/{code}
    POST /internal-api/v1/notifications/messages
    GET  /internal-api/v1/notifications/messages/{id}
    GET  /internal-api/v1/notifications/messages?tenantId=...
    POST /internal-api/v1/notifications/messages/{id}/send

发送成功后状态 SENT 并写 sent_at；失败状态 FAILED 并记录安全错误文案；
已发送消息再次发送返回 409。

### 5.3 构建与验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-notification-service -am test
    ./mvnw verify
    bash scripts/up.sh

    curl -s http://127.0.0.1:8080/admin-api/v1/notifications/templates

## 6. 预期输出

    Tests run: 25, Failures: 0, Errors: 0, Skipped: 0
    BUILD SUCCESS

notification_db 出现 flyway_schema_history 与两张业务表；
welcome-email 模板可查询，创建消息后可发送并变为 SENT。

## 7. 验证命令

    docker exec barezen-postgres psql -U postgres -d notification_db -c '\dt'

## 8. 常见问题

**发送返回冲突。**
消息已经是 SENT，不允许重复发送；失败消息可以重发。

**模板不存在。**
先创建模板或使用 seed 的 welcome-email。

**日志中出现完整邮箱。**
不应该出现；logging 渠道只输出掩码后的收件人。

## 9. 提交说明

    提交说明：feat: 实现通知模板与消息业务
    查看提交：git log -1 --format='%H %s'

## 对应提交

    feat: 实现通知模板与消息业务
    361540c
