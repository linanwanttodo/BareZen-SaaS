# 第 142 步：客户与订阅按资源归属校验

延续第 141 步：客户与订阅的按 ID 查询同样只受参数级拦截器保护，
非管理员拿到 ID 即可跨租户读取。

## 1. 修复

`InternalSubscriptionController` 的 `GET /customers/{id}` 与
`GET /subscriptions/{id}` 在加载视图后调用 `ResourceTenantGuard`：

1. 非成员返回 404；
2. 管理员与不带调用者头的内部调用放行；
3. 启用条件与租户拦截器一致（`tenant-scope.enforcement-enabled`）。

## 2. 验证

common-web 与 subscription 模块测试全绿（含既有 78 个订阅用例）。

## 3. 已知剩余

用量事件按 ID 作废/查询与权益 `grant` 的 JSON 体租户仍需单独接入或改为
查询参数；列入后续步骤。

## 4. 文件

    backend/services/barezen-subscription-service/src/main/java/com/barezen/saas/subscription/web/InternalSubscriptionController.java

## 5. 对应提交

- fix: 客户与订阅按资源归属校验租户
- docs: 补充客户订阅归属校验教程
