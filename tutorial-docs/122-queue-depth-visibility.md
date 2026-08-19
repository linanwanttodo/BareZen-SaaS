# 第 122 步：队列与死信深度可见性

上线体检记录：只有服务健康状态，没有消息积压视图。订阅事件消费变慢时，
运营只能登服务器看管理接口，无法在控制台判断是积压、无人消费还是已进死信。
本步在管理台增加队列深度页签。

## 1. 契约

新增两个平台契约：

1. `QueueDepthItem`：队列名、消息数、消费者数、是否死信。
2. `QueueDepthResponse`：队列列表、检查时间、管理接口是否可用。

消息数取 `messages_ready` 与 `messages_unacknowledged` 之和，等待确认的消息
同样占用积压。只返回队列元数据，不返回管理接口地址、虚拟主机或凭据。

## 2. 网关探测

新增 `QueueDepthProbe`：

1. 用管理接口 `GET /api/queues/{vhost}` 读取全部队列，Basic 认证凭据来自配置。
2. 只保留 `barezen.` 前缀队列；名称以 `.dlq` 结尾的标记为死信。
3. 结果按队列名排序，页面展示稳定。
4. 超时 2 秒；未配置地址或用户名、管理接口报错、响应无法解析时返回空列表并
   标记 `available=false`，不把依赖故障折叠成空队列。
5. 解析用私有 Jackson 实例，不依赖容器里的 `ObjectMapper` bean。

`SystemController` 新增 `GET /platform-api/v1/system/queues`，与
`/system/services` 共用同一访问控制：dev 环境放行；非 dev 需要
`PLATFORM_ADMIN` 角色且持有 `PLATFORM.SYSTEM.READ` 权限。

## 3. 配置与部署

1. 网关配置新增 `barezen.platform.rabbitmq-management-url`、`rabbitmq-vhost`、
   `rabbitmq-username`、`rabbitmq-password`。
2. compose 为网关注入容器网络内的管理接口地址与凭据；
   密码沿用 `BAREZEN_RABBITMQ_PASSWORD`，生产文件要求显式设置。
3. 未注入凭据时接口返回 `available=false`，前端显示「队列监控未配置」。

## 4. 前端

系统服务页在服务状态下方增加「消息队列」区块：

1. 汇总队列数、积压消息总数与死信队列数。
2. 表格列出队列名、消息数、消费者数与类型标签；死信队列用警示色标签。
3. 服务状态与队列深度并行加载；队列接口失败只让区块不可用，不影响服务列表。
4. 窄屏转为纵向卡片，与其他页面一致。

## 5. 文件

    backend/contracts/barezen-api-contracts/src/main/java/com/barezen/saas/contracts/api/platform/QueueDepthItem.java
    backend/contracts/barezen-api-contracts/src/main/java/com/barezen/saas/contracts/api/platform/QueueDepthResponse.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/platform/QueueDepthProbe.java
    backend/gateway/barezen-gateway/src/main/java/com/barezen/saas/gateway/platform/SystemController.java
    backend/gateway/barezen-gateway/src/main/resources/application.yml
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/platform/QueueDepthProbeTest.java
    backend/gateway/barezen-gateway/src/test/java/com/barezen/saas/gateway/platform/SystemControllerTest.java

    frontend/packages/shared-types/src/index.ts
    frontend/packages/api-client/src/index.ts
    frontend/apps/admin-console/src/pages/ServicesPage.vue

    infrastructure/docker-compose.yml
    docs/API.md
    docs/DEPLOYMENT.md

## 6. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B -pl backend/gateway/barezen-gateway -am test

结果：

    barezen-gateway  88 个测试，0 失败（新增 4 个队列探测与访问控制用例）
    BUILD SUCCESS

前端：

    pnpm --filter @barezen/admin-console typecheck
    pnpm --filter @barezen/admin-console test
    pnpm --filter @barezen/admin-console build

结果：类型检查通过，4 个测试通过，构建成功。

本地容器验证：

    curl -s http://127.0.0.1:8080/platform-api/v1/system/queues

结果：`available=true`，返回 20 个 `barezen.*` 队列，按名称排序，
其中 10 个 `.dlq` 队列标记 `deadLetter=true`；响应不含管理接口地址或凭据。

## 7. 对应提交

1. `feat: 管理台增加队列深度查询`
2. `docs: 补充队列深度教程`
