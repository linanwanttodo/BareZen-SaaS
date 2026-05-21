# 第 87 步：客户列表、更新与停用

客户此前只有创建、按 ID 与按邮箱查询，没有列表与维护入口。本步补齐客户管理：

## 1. 接口

    GET /admin-api/v1/subscriptions/tenants/{tenantId}/customers?page=&size=
    PUT /admin-api/v1/subscriptions/customers/{id}

1. 列表按租户过滤、创建时间倒序，返回 `X-Total-Count`、`X-Page`、`X-Page-Size`。
2. 更新请求包含名称、外部引用与状态；名称为必填，外部引用为空表示清空，
   状态缺省保持原值。
3. 状态只接受 `ACTIVE` 与 `DISABLED`，其他值返回 400。

列表需要 `SUBSCRIPTION.READ`，更新需要 `SUBSCRIPTION.WRITE`。

## 2. 业务规则

`SubscriptionService`：

1. `listCustomers(tenantId, page, size)`：分页大小上限 100。
2. `updateCustomer(id, request)`：客户不存在 404；名称与外部引用复用既有规则；
   状态非法返回 `COMMON_INVALID_ARGUMENT`。

`CustomerRepository` 增加
`findByTenantIdOrderByCreatedAtDesc(tenantId, pageable)`。

## 3. 测试

`SubscriptionApiTest` 新增 4 个用例：

1. `listsCustomersByTenantWithPagination`：三个客户分两页返回，
   `X-Total-Count=3`。
2. `updatesCustomerProfileAndStatus`：名称、外部引用、状态更新后按 ID 可读回。
3. `invalidCustomerStatusReturnsInvalidArgument`：非法状态 400。
4. `updateUnknownCustomerReturnsNotFound`：客户不存在 404。

## 4. 管理端客户页

新增 `CustomersPage.vue`：

1. 输入租户 ID 加载客户，表格展示邮箱、名称、外部引用、状态、创建时间。
2. 行内「编辑」展开表单，可修改名称、外部引用与启用状态；保存中禁用按钮。
3. 状态使用共享 `StatusLabel` 显示中文。
4. 导航新增「客户」入口，窄屏表格按既有模式降级为标签行。

## 5. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw verify

    cd frontend
    pnpm --filter admin-console build
    pnpm test:e2e

## 6. 预期输出

全量 458 个测试通过；e2e 冒烟 8 个用例通过，导航 12 项。

## 7. 设计取舍

1. 列表使用独立路径 `/tenants/{tenantId}/customers`，避免与
   `/customers?email=&tenantId=` 的参数匹配冲突。
2. 软停用（状态 `DISABLED`）而不是物理删除，保留订阅与账单的引用链。
3. 更新为整体提交（名称为必填），避免部分字段语义不清；外部引用空串统一为 null。

## 8. 对应提交

    aeb1942 feat: 客户支持列表更新与停用
    e025fe4 feat: 管理端新增客户页面
