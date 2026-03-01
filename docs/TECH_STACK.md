# BareZen-SaaS 技术栈与兼容性基线

- 更新日期：2026-11-27
- 适用阶段：基础骨架
- 状态：已验证核心组合，待架构审核

## 1. 最终版本

| 组件 | 版本 | 状态 |
|---|---|---|
| JDK | 21.0.13.1 | 已安装并验证 |
| Maven | 3.9.12 | 已验证 |
| Maven Wrapper | 3.9.12 | 待步骤 1 生成 |
| Spring Boot | 4.0.10 | 依赖解析与启动通过 |
| Spring Cloud | 2025.1.5 | 依赖解析与运行通过 |
| Spring Framework | 7.0.11 | 依赖树确认 |
| Spring Cloud Alibaba | 2025.1.0.0 | Nacos 发现/配置通过 |
| Nacos Server | 3.1.1 | 容器启动与注册通过 |
| Nacos Client | 3.1.1 | 依赖树确认 |
| Spring Cloud Gateway | 5.0.5 | 路由探针通过 |
| Node.js | 24.15.0 | 本机环境 |
| pnpm | 12.21.0 | 本机环境 |
| Docker | 29.1.3 | 本机环境 |
| PostgreSQL | 16.x | 待步骤 6 固定补丁版本 |
| RabbitMQ | 4.x | 待步骤 5 固定补丁版本 |
| Redis | 7.x | 待步骤 6 固定补丁版本 |

Java 21 路径：

```text
/usr/lib/jvm/java-21-openjdk-amd64
```

本机默认 `java` 是 24.0.2，项目必须显式切换：

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
export PATH="$JAVA_HOME/bin:$PATH"
```

## 2. 官方依据

1. Spring Cloud 2025.1.x 官方兼容页声明支持 Spring Boot 4.0.x 和 4.1.x，自 2025.1.2 起覆盖。
   参考：https://spring.io/projects/spring-cloud
2. Spring Cloud Alibaba 2025.1.0.0 发布说明声明 Boot 4.0.0、Cloud 2025.1.0、Nacos Client 3.1.1。
   参考：https://github.com/alibaba/spring-cloud-alibaba/releases
3. Spring Cloud Gateway 5.0.5 使用新 starter：
   `org.springframework.cloud:spring-cloud-starter-gateway-server-webflux`。
   属性前缀为 `spring.cloud.gateway.server.webflux`。
4. Nacos 3.1.1 使用 Docker 镜像 `nacos/nacos-server:v3.1.1`。
5. 不使用 Spring Cloud 2026.0.0，当前没有 SCA 官方支持依据。

## 3. 实际验证记录

验证在 `/tmp` 临时探针中完成，未修改项目源码。

### 3.1 依赖解析

- Boot 4.0.10 可解析。
- Cloud 2025.1.5 可解析。
- SCA 2025.1.0.0 可解析。
- 实际依赖树包含：
  - `spring-core:7.0.11`
  - `spring-webmvc:7.0.11`
  - `spring-cloud-commons:5.0.5`
  - `spring-cloud-context:5.0.5`
  - `spring-cloud-gateway-server-webflux:5.0.5`
  - `nacos-client:3.1.1`

### 3.2 Nacos Server 3.1.1

启动命令要求：

```text
NACOS_AUTH_TOKEN=<Base64 字符串>
NACOS_AUTH_IDENTITY_KEY=<非空字符串>
NACOS_AUTH_IDENTITY_VALUE=<非空字符串>
```

即使 `NACOS_AUTH_ENABLE=false`，缺少上述变量容器仍会退出。开发环境也必须提供本地随机值。

可用健康检查：

```text
GET http://127.0.0.1:8848/nacos/v1/ns/operator/metrics
```

返回 `{"status":"UP"}`。`/nacos/v1/console/health/readiness` 在 3.1.1 返回 404，不使用。

Nacos 3 的 API 端口为 8848，控制台默认 8080。控制台不映射公网。

### 3.3 服务启动与注册

- Boot 4.0.10 探针在 JDK 21 启动成功。
- 注册到 Nacos 3.1.1 成功。
- 实例健康，元数据包含 `preserved.register.source=SPRING_CLOUD`。

### 3.4 Gateway

- 使用 `spring-cloud-starter-gateway-server-webflux` 启动成功。
- 注册到 Nacos 成功。
- 显式路由 `/probe` 返回 `probe-ok`。

### 3.5 配置中心

- 使用 `spring.config.import: nacos:<data-id>?group=DEFAULT_GROUP`。
- 成功读取 `probe.message=from-nacos`。
- 不使用已移除的 bootstrap 方式。

## 4. 兼容性结论

采用的组合：

```text
Spring Boot 4.0.10
Spring Cloud 2025.1.5
Spring Cloud Alibaba 2025.1.0.0
Nacos Server/Client 3.1.1
```

结论：

1. 核心链路可用：依赖解析、服务启动、Nacos 注册、服务发现、配置读取、Gateway 路由。
2. 该组合不是 SCA 发布说明逐项声明的补丁组合。SCA 声明的是 Boot 4.0.0、Cloud 2025.1.0。
3. 由于核心链路已实测通过，骨架阶段采用上述补丁版本。
4. 如果引入未验证的 SCA 组件后出现兼容问题，回退到官方声明组合：
   `Boot 4.0.0 + Cloud 2025.1.0 + SCA 2025.1.0.0`。
5. 版本回退必须记录到本文件，不静默修改。

## 5. 尚未验证

以下项目在对应步骤验证前不得进入生产路径：

| 项目 | 验证步骤 | 风险 |
|---|---|---|
| Spring AMQP 4 + Jackson 3 序列化 | 5 | 消息转换 API 可能变化 |
| Flyway 零迁移启动 | 6 | 空迁移目录行为 |
| Nacos 生产认证/TLS | 后续 | 仅验证开发免认证 |
| MyBatis / MyBatis-Plus | 业务阶段 | Boot 4 兼容性未知 |
| XXL-JOB | 业务阶段 | Boot 4 兼容性未知 |
| SpringDoc 业务 API | 业务阶段 | 版本组合未知 |
| Stripe SDK | 支付阶段 | 未验证 |
| RabbitMQ 4.x 镜像 | 5 | 补丁版本未锁定 |
| PostgreSQL 16.x 镜像 | 6 | 补丁版本未锁定 |
| VitePress、Scalar、Element Plus | 18-22 | 版本组合未锁定 |

## 6. 维护规则

1. 每个版本变更必须有验证命令和结果。
2. 不使用 `latest`、SNAPSHOT、MILESTONE 或 RC。
3. 补丁升级单独提交，不与其他功能混合。
4. 依赖版本统一放在 `backend/bom`，服务不重复声明版本。
5. 本文件与设计文档冲突时，以最新验证记录为准，并同步修订设计文档。
