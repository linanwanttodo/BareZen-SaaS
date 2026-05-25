# 第 90 步：Webhook 签名密钥轮换

端点创建后签名密钥不可更换，密钥泄露只能停用后重建端点。本步支持轮换：

## 1. 接口

    POST /admin-api/v1/webhooks/endpoints/{id}/rotate-secret

需要 `WEBHOOK.WRITE`。请求体可选：

    {"secret": "自定义密钥"}

1. 未提供 secret 时服务端生成 32 字节随机值，Base64 URL 安全编码（43 字符）。
2. 提供时复用创建校验：长度 16 到 100。
3. 响应 `{endpointId, secret}`，原文只在本次响应返回；后续列表仍只显示掩码。

轮换立即生效：之后所有投递使用新密钥签名，旧密钥失效。接收方需先更新配置。

## 2. 前端

Webhook 页面端点操作新增「轮换密钥」：

1. 点击后确认提示旧密钥立即失效。
2. 成功后页面显示「新签名密钥（只显示一次）」，等宽字体展示，换行不截断。
3. 重新加载端点列表时清除一次性展示内容。

## 3. 测试

`WebhookApiTest` 新增 2 个用例：

1. `rotatesEndpointSecretAndReturnsPlaintextOnce`：不传 secret 时返回随机密钥
   （长度不少于 16）；传自定义 secret 时原样返回；两次结果不同。
2. `rotatingUnknownEndpointReturnsNotFound`：端点不存在 404。

## 4. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-webhook-service -am test
    ./mvnw verify

    cd frontend
    pnpm --filter admin-console build
    pnpm test:e2e

## 5. 预期输出

全量 462 个测试通过；e2e 冒烟 8 个用例通过。

## 6. 手工验证

1. 打开 Webhook 页面，点击端点「轮换密钥」并确认。
2. 页面显示新密钥；再次加载端点后不再显示。
3. 旧密钥签名的回调被接收方拒绝，新密钥签名通过（接收方需同步更新）。

## 7. 设计取舍

1. 服务端生成随机密钥而不是强制调用方提供，降低弱密钥风险；
   同时保留自定义入口，兼容调用方自有密钥管理体系。
2. 一次响应返回原文，不在数据库或接口再次暴露；数据库仍保存原文用于签名，
   这是 Webhook 签名的必要前提。
3. 轮换不改变端点状态与事件订阅，减少对接收方的影响面。

## 8. 对应提交

    8d61825 feat: Webhook 端点支持签名密钥轮换
    524f9bc feat: 管理端支持轮换 Webhook 密钥
