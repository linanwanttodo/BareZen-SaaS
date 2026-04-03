# 第 25 步：租户、成员与开发者应用

本步实现租户服务的业务闭环：租户、成员、开发者应用，各自使用 tenant_db。

## 1. 本步目标

1. tenant_db 建立 tenants、tenant_members、applications 三张表。
2. 提供创建/查询租户、添加成员、创建应用的内部接口。
3. slug、成员角色、应用名称规则可测试，冲突返回 409。
4. 开发环境种入 demo 租户，生产配置不加载种子。

## 2. 非目标

1. 不实现分页、删除、停用租户。
2. 不实现 API Key 签发与调用鉴权。
3. 不跨服务读取 identity_db，成员 user_id 只按值引用。
4. 不提供控制台页面。

## 3. 前置条件

1. 已完成第 24 步，身份服务可用。
2. PostgreSQL 已运行，tenant_db 所有者是 tenant_user。

## 4. 新增或修改的文件

    backend/services/barezen-tenant-service/
    ├── pom.xml                                     补充 Spring Data JPA
    ├── src/main/java/.../tenant/                   实体、仓库、规则与服务
    ├── src/main/java/.../member/                   成员实体、角色与状态
    ├── src/main/java/.../application/              开发者应用实体
    ├── src/main/java/.../web/                      内部接口与视图
    ├── src/main/resources/db/migration/V1__tenant_schema.sql
    ├── src/main/resources/db/seed/V2__tenant_seed.sql
    ├── src/main/resources/application.yml           Flyway 目录、JPA
    ├── src/main/resources/application-prod.yml      只加载 migration
    └── src/test/java/.../TenantApiTest.java         真实端口接口测试

## 5. 执行命令

### 5.1 表结构

    tenants(id, name, slug unique, status, created_at, updated_at)
    tenant_members(id, tenant_id, user_id, role, status, created_at,
                   unique(tenant_id, user_id))
    applications(id, tenant_id, name, client_id unique, status, created_at,
                 unique(tenant_id, name))

### 5.2 接口

    POST /internal-api/v1/tenants
    GET  /internal-api/v1/tenants/{id}
    GET  /internal-api/v1/tenants?slug=...
    POST /internal-api/v1/tenants/{id}/members
    GET  /internal-api/v1/tenants/{id}/members
    POST /internal-api/v1/tenants/{id}/applications
    GET  /internal-api/v1/tenants/{id}/applications

规则：

1. slug 长度 3-40，只允许小写字母、数字和中间连字符。
2. 成员角色只允许 OWNER、ADMIN、MEMBER。
3. clientId 由服务端生成，格式 app_ 加 24 位小写十六进制。

### 5.3 构建与验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-tenant-service -am test
    ./mvnw verify
    bash scripts/up.sh

    docker exec barezen-postgres psql -U postgres -d tenant_db -c '\dt'
    docker exec barezen-tenant-service sh -c \
      "wget -qO- 'http://127.0.0.1:8080/internal-api/v1/tenants?slug=demo'"

## 6. 预期输出

    Tests run: 17, Failures: 0, Errors: 0, Skipped: 0
    BUILD SUCCESS

tenant_db 出现 flyway_schema_history、tenants、tenant_members、applications，
所有者为 tenant_user；demo 租户可查询。

## 7. 验证命令

    docker exec barezen-tenant-service sh -c \
      "wget -qO- --header='Content-Type: application/json' \
       --post-data='{\"name\":\"Acme Corp\",\"slug\":\"acme-corp\"}' \
       http://127.0.0.1:8080/internal-api/v1/tenants"

预期返回 200 与租户视图；重复 slug 返回 409。

## 8. 常见问题

**迁移没有执行。**
确认 pom 中有 spring-boot-flyway，且 application.yml 的 flyway.locations 包含 db/migration。

**创建成员报外键失败。**
成员 user_id 必须是合法 UUID；本服务不校验身份服务是否存在该用户。

**重复应用名返回 409 而不是覆盖。**
应用名在同一租户内唯一，这是刻意约束。

## 9. 提交说明

    提交说明：feat: 实现租户与开发者应用业务
    查看提交：git log -1 --format='%H %s'

## 对应提交

    feat: 实现租户与开发者应用业务
    20749cd
