# 快速开始

本文用最短路径跑通一个第三方 SaaS 接入 BareZen 的完整流程：注册开发者账号、
创建应用、创建产品与套餐、创建结账会话、完成支付、订阅生效。

## 1. 启动本地环境

```bash
# 基础设施与后端
./scripts/up.sh

# 前端四个应用
cd frontend
pnpm --filter @barezen/admin-console dev      # http://127.0.0.1:5130
pnpm --filter @barezen/developer-portal dev   # http://127.0.0.1:5131
pnpm --filter @barezen/hosted-checkout dev    # http://127.0.0.1:5132
pnpm --filter @barezen/docs dev               # http://127.0.0.1:5176
```

所有端口只绑定 `127.0.0.1`。

## 2. 注册开发者账号

打开开发者门户 `http://127.0.0.1:5131/register`，填写邮箱、显示名称与密码。
提交后查收验证邮件，打开其中的链接完成验证，然后登录。

本地开发环境通知渠道是日志通道，验证链接可从
`notification_db.notification_messages` 的 payload 中取出。

## 3. 创建应用与密钥

登录后进入「工作区」，选择租户，创建开发者应用。创建成功后页面只显示一次
API Key 与签名密钥，请立即保存；之后只显示前缀。

密钥泄露时在工作区点击「轮换密钥」，旧 Key 立即失效。

## 4. 创建产品、套餐与价格

在管理后台「产品目录」选择租户，依次创建产品、套餐与价格。金额以分为单位，
页面按元输入并自动换算。

目录按租户隔离：不同租户可以使用相同的产品编码，互不可见。

## 5. 创建结账会话

第三方服务端调用开放 API：

```bash
TS=$(date +%s)
NONCE="nonce123456789"
BODY='{"customerId":"<客户 ID>","planId":"<套餐 ID>","priceId":"<价格 ID>"}'
DIGEST=$(printf '%s' "$BODY" | openssl dgst -sha256 -hex | sed 's/^.*= //')
CANON=$(printf 'POST\n/open-api/v1/checkout/sessions\n%s\n%s\n%s' "$TS" "$NONCE" "$DIGEST")
SIG=$(printf '%s' "$CANON" | openssl dgst -sha256 -hmac "$SECRET" -hex | sed 's/^.*= //')

curl -X POST http://127.0.0.1:8080/open-api/v1/checkout/sessions \
  -H "X-Api-Key: $KEY" \
  -H "X-BareZen-Timestamp: $TS" \
  -H "X-BareZen-Nonce: $NONCE" \
  -H "X-BareZen-Signature: $SIG" \
  -H "Content-Type: application/json" \
  -d "$BODY"
```

响应中的 `id` 即结账会话 ID。

## 6. 完成支付

把终端客户引导到 `http://127.0.0.1:5132/checkout/<会话 ID>`。页面从服务端读取
商品、套餐、金额与到期时间，客户端不能指定价格。本地开发选择「本地测试渠道」
即可完成支付。

支付成功后订阅自动激活，账单生成，权益授予，Webhook 投递。

## 7. 验证结果

在管理后台依次检查：

- 订阅页：订阅状态为 ACTIVE；
- 账单页：已生成账单并登记付款；
- 权益页：客户拥有套餐绑定的权益；
- Webhook 页：端点收到投递记录（配置了端点时）。

## 常见问题

**开放 API 返回 401**：检查签名串是否为五行、时间戳是否在 300 秒内、
Nonce 是否重复使用。

**结账页显示 Session 无效**：会话 30 分钟过期，或套餐与价格已归档。

**登录返回 401**：账号可能仍处于待验证状态，先完成邮箱验证。
