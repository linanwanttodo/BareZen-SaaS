# 第 07 步：添加网关骨架与安全边界

> 本步只完成网关的显式路由、Trace 边界、CORS 白名单、服务状态聚合和端口隔离，不实现认证、限流和任何业务路由。

## 1. 本步目标

1. 新增 `backend/gateway/barezen-gateway`，Spring Cloud Gateway 5.0.5（WebFlux 版）。
2. 只使用显式路由：`/platform-api/v1/system/services` 与 `/platform-api/v1/system/environment`。
3. `/internal-api/**` 不进入路由表；不提供任何动态服务名代理；关闭服务发现自动路由。
4. Trace 边界：网关不信任外部 `traceparent`，生成新 trace 并返回 `X-Request-Id`。
5. CORS 白名单来自配置，禁止 `*` 与凭证同时使用。
6. 服务状态聚合：dev 开放，非 dev 且未实现认证时默认拒绝；响应不含实例详情。
7. 管理端口 19090 与业务端口 8080 分离，Actuator 只暴露 health、info、prometheus。
8. 提供独立 Dockerfile。

## 2. 非目标

1. 不实现 JWT 校验、API Key 校验或登录。
2. 不实现 Redis 限流，只保留配置边界（限流键与响应格式已定义在设计中）。
3. 不添加业务路由；业务阶段逐个显式添加。
4. 不注册 Nacos（运行时配置已备好，本地集成在第 23 步）。
5. 不实现请求体大小限制的具体网关配置。

## 3. 前置条件

1. 已完成第 01 至 06 步。
2. JDK 21 已设置：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 4. 新增或修改的文件

```text
backend/
├── pom.xml                                             修改：聚合 gateway
└── gateway/
    ├── pom.xml                                         新增
    └── barezen-gateway/
        ├── pom.xml                                     新增
        ├── Dockerfile                                  新增
        └── src/
            ├── main/java/com/barezen/saas/gateway/
            │   ├── GatewayApplication.java
            │   ├── config/GatewaySecurityConfiguration.java
            │   ├── config/GatewayWebClientConfiguration.java
            │   ├── platform/SystemController.java
            │   ├── status/ServiceStatusProbe.java
            │   ├── status/ServiceDiscoveryAddresses.java
            │   └── trace/GatewayTraceFilter.java
            ├── main/resources/
            │   ├── application.yml
            │   ├── application-dev.yml
            │   ├── application-prod.yml
            │   └── logback-spring.xml
            └── test/java/com/barezen/saas/gateway/
                ├── cors/CorsConfigurationTest.java
                ├── route/GatewayRouteConfigurationTest.java
                └── status/ServiceStatusProbeTest.java

tutorial-docs/
├── 07-gateway.md                                       新增
├── README.md                                           更新步骤索引
└── COMMIT_LEDGER.md                                    更新第 07 步状态
```

## 5. 执行命令

### 5.1 依赖

```xml
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-gateway-server-webflux</artifactId>
</dependency>
<dependency>
    <groupId>com.alibaba.cloud</groupId>
    <artifactId>spring-cloud-starter-alibaba-nacos-discovery</artifactId>
</dependency>
```

Boot 4 中网关 starter 更名为 `spring-cloud-starter-gateway-server-webflux`，
属性前缀为 `spring.cloud.gateway.server.webflux`。

公共模块 `barezen-common-web`、`barezen-common-security` 带入 servlet 栈，
网关必须排除 `spring-boot-starter-tomcat` 并设置 `spring.main.web-application-type: reactive`，
否则 Tomcat 与 Netty 的反应式管理上下文自动配置冲突，应用启动失败。

### 5.2 显式路由

```yaml
spring:
  cloud:
    gateway:
      server:
        webflux:
          routes:
            - id: platform-system-services
              uri: forward:/platform-api/v1/system/services
              predicates:
                - Path=/platform-api/v1/system/services
            - id: platform-system-environment
              uri: forward:/platform-api/v1/system/environment
              predicates:
                - Path=/platform-api/v1/system/environment
```

测试断言：

1. 路由谓词中不出现 `internal-api` 与 `{service}`。
2. 路由目标不使用 `lb:` 动态负载均衡（服务发现 locator 未生效的证明）。
3. 平台路由注册存在。

### 5.3 Trace 边界

`GatewayTraceFilter` 是 `GlobalFilter`，最高优先级：

1. 外部请求边界：默认不信任客户端 `traceparent`，每个请求生成新 traceId。
2. 向下游传播新的 `traceparent`。
3. 响应返回 `X-Request-Id` 和 `traceparent`。

### 5.4 CORS 白名单

```yaml
barezen:
  security:
    cors:
      allowed-origins: ${BAREZEN_SECURITY_CORS_ALLOWED_ORIGINS:http://127.0.0.1:5173,...,5176}
```

方法与头显式列出，`allowCredentials=true` 时来源不能是 `*`。
测试覆盖：白名单来源通过、未知来源拒绝、通配拒绝、空白名单拒绝全部来源。

### 5.5 服务状态聚合

`ServiceStatusProbe` 探测 11 个服务（网关自身加 10 个业务服务）：

| 状态 | 含义 |
|---|---|
| UP | 健康端点返回 2xx |
| DOWN | 健康端点返回非 2xx 或连接失败 |
| UNKNOWN | 服务发现中无实例 |

单个服务探测超时 2 秒，失败不阻塞整体聚合。响应只包含服务名、状态、检查时间。
`ServiceDiscoveryAddresses` 只向内部调用暴露地址；任何对外响应不得包含
从服务发现取到的 IP、端口、实例 ID 或元数据。

访问控制：

1. dev profile：开放。
2. 非 dev 且未实现认证：返回 403，不降级开放。
3. 认证实现后：仅 `PLATFORM_ADMIN` 角色可访问（预留，业务阶段实现）。

### 5.6 端口隔离

```yaml
server:
  port: 8080
management:
  server:
    port: 19090
  endpoints:
    web:
      exposure:
        include: health,info,prometheus
```

管理端口不映射到 `0.0.0.0`；Compose 中只在内网暴露。生产环境缺少安全配置时
`SecurityStartupGuard` 拒绝启动。

### 5.7 构建

```bash
./mvnw -pl backend/gateway/barezen-gateway -am verify
```

## 6. 预期输出

```text
[INFO] BareZen Gateway ..................................... SUCCESS
[INFO] BUILD SUCCESS
```

测试结果：

```text
Tests run: 4, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.gateway.cors.CorsConfigurationTest
Tests run: 3, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.gateway.route.GatewayRouteConfigurationTest
Tests run: 2, Failures: 0, Errors: 0, Skipped: 0 -- in com.barezen.saas.gateway.status.ServiceStatusProbeTest
```

构建产出可执行 jar：`target/barezen-gateway-1.0.0-SNAPSHOT.jar`。

## 7. 验证命令

```bash
./mvnw -pl backend/gateway/barezen-gateway -am verify
cat backend/gateway/barezen-gateway/target/surefire-reports/*.txt
```

检查路由配置不含动态代理：

```bash
grep -A2 'routes:' backend/gateway/barezen-gateway/src/main/resources/application.yml
grep -rn 'lb:\|{service}' backend/gateway/barezen-gateway/src/main/resources || echo '无动态代理'
```

## 8. 常见问题

**启动报 `Spring MVC found on classpath, which is incompatible with Spring Cloud Gateway`。**
公共 web/security 模块带入了 servlet 栈。网关 POM 排除 `spring-boot-starter-tomcat`，
并设置 `spring.main.web-application-type: reactive`。

**报 `reactiveWebChildContextFactory ... already been defined ... and overriding is disabled`。**
classpath 上同时存在 Tomcat 与 Netty 的反应式管理上下文自动配置，原因同上，
排除 `spring-boot-starter-tomcat` 后消失。

**`WebClient$Builder` 无 Bean。**
`spring-boot-starter-webflux` 不再自动提供 Builder。在网关配置类中声明
`WebClient.builder()` Bean。

**`RouteProperties` 类不存在。**
Boot 4 / Gateway 5 中应使用 `org.springframework.cloud.gateway.config.GatewayProperties`，
`getRoutes()` 返回 `RouteDefinition` 列表。

**测试上下文加载失败，报 nacos 连接错误。**
测试属性中设置 `spring.cloud.nacos.discovery.enabled=false`、
`spring.cloud.nacos.config.enabled=false` 和空 `spring.config.import`。

**服务状态聚合报 403。**
非 dev profile 且认证未实现时这是预期行为。开发环境使用
`--spring.profiles.active=dev`。

## 9. 提交说明

```text
提交说明：feat: 添加网关骨架与安全边界
查看提交：git log -1 --format='%H %s'
```

## 对应提交

    feat: 添加网关骨架与安全边界
    0e467bf
