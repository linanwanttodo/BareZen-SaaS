# 第 119 步：清理遗留死代码与过期注释

上线体检中记录了几处死代码与失真注释，一直留到现在。本步逐项清理，
不改变任何行为。

## 1. 删除未调用的私有方法

`RefreshTokenService.requireUsable` 是早期刷新令牌实现留下的方法，
`consume` 改为条件更新后不再被调用，直接删除。

## 2. 删除无消费方的安全配置字段

`BareZenSecurityProperties` 中的 `jwtPublicKey`、`jwtIssuer`、`jwtAudience`、
`apiKeyConfig` 四个字段没有任何代码读取：JWT 由身份服务与网关各自持有密钥，
API Key 校验走租户服务。留着只会误导运维去配置无效变量，一并删除。

## 3. 修正过期脚本注释

`scripts/infra-up.sh` 的注释写着会启动 Redis 与 OTel Collector，实际 compose
里没有这两个服务。注释改为实际启动的组件清单。

## 4. 文件

    backend/services/barezen-identity-service/src/main/java/com/barezen/saas/identity/auth/RefreshTokenService.java
    backend/platform/barezen-common-security/src/main/java/com/barezen/saas/common/security/guard/BareZenSecurityProperties.java
    scripts/infra-up.sh

## 5. 验证

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    ./mvnw -o -B verify

结果：全量 BUILD SUCCESS，身份服务与公共安全模块测试全部通过。
删除后编译无未使用符号告警，配置绑定不受影响。

## 6. 已知限制

1. 定时任务锁表仍由运行时创建，未走 Flyway。
2. 网关限流与 Nonce 去重仍是单实例内存实现。

## 对应提交

| 提交 | 说明 |
|---|---|
| 8b0da4d | chore: 清理未使用的配置与私有方法 |
| （本教程提交） | docs: 补充清理教程 |