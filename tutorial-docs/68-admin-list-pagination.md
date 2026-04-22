# 第 68 步：管理端列表分页

本步把管理端剩余的 12 个列表全部改为数据库分页，并在管理后台补齐翻页操作。
此前只有通知消息与 Webhook 投递两个列表支持分页，其余列表会一次性返回全部数据。

## 1. 本步目标

1. 租户、租户应用、产品、套餐、价格、订阅、支付、账单、计量项、用量事件、权益、通知模板全部支持 `page`、`size`。
2. 分页在数据库执行，不在内存截取。
3. 统一返回 `X-Total-Count`、`X-Page`、`X-Page-Size` 三个响应头。
4. 页码从 0 开始；`page` 为负归零；`size` 小于 1 视为 20，大于 100 截断为 100。
5. 管理后台为每个列表增加上一页/下一页，首末页按钮禁用。
6. 切换租户、客户、产品、计量项时重置到第 0 页，避免用旧页码查询新主体。
7. 新增分页测试，逐项断言响应头与当页条数。

## 2. 非目标

1. 不实现任意跳页与页码输入。
2. 不实现排序参数，排序仍由仓储方法名固定。
3. 不实现总数缓存在前端。
4. 不修改开放 API 的分页实现。
5. 不改造 `/products/{id}/detail` 聚合端点。

## 3. 统一分页约定

请求参数：

    page=0&size=20

响应头：

    X-Total-Count: 57
    X-Page: 0
    X-Page-Size: 20

响应体保持原有数组结构，不包裹分页对象：

    {
      "data": [ ... ],
      "error": null
    }

这样做的好处是旧客户端不需要改解析逻辑；需要总数的一方读取响应头即可。
元数据放响应头也与已有的通知、Webhook 分页保持一致。

## 4. 覆盖的接口

| 列表 | 接口 | 排序 |
|---|---|---|
| 租户 | `GET /internal-api/v1/tenants` | 创建时间倒序 |
| 租户应用 | `GET /internal-api/v1/tenants/{id}/applications` | 创建时间正序 |
| 产品 | `GET /internal-api/v1/catalog/products` | 创建时间倒序 |
| 套餐 | `GET /internal-api/v1/catalog/products/{id}/plans` | 创建时间正序 |
| 价格 | `GET /internal-api/v1/catalog/plans/{id}/prices` | 创建时间正序 |
| 订阅 | `GET /internal-api/v1/subscriptions/subscriptions?customerId=` | 创建时间倒序 |
| 支付意图 | `GET /internal-api/v1/payments/intents?customerId=` | 创建时间倒序 |
| 账单 | `GET /internal-api/v1/billing/invoices?customerId=` | 创建时间倒序 |
| 计量项 | `GET /internal-api/v1/usage/meters?tenantId=` | 创建时间倒序 |
| 用量事件 | `GET /internal-api/v1/usage/events?meterId=&customerId=&from=&to=` | 发生时间倒序 |
| 权益 | `GET /internal-api/v1/entitlements/entitlements?customerId=` | 周期起点倒序 |
| 通知模板 | `GET /internal-api/v1/notifications/templates` | 编码正序 |

管理端经网关访问时路径前缀为 `/admin-api/v1/...`，网关重写到内部路径，分页参数与响应头原样透传。

## 5. 后端实现

### 5.1 仓储

每个仓储新增接收 `Pageable` 的重载，例如：

    Page<ProductEntity> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<InvoiceEntity> findByCustomerIdOrderByCreatedAtDesc(
            UUID customerId, Pageable pageable);

用量事件原来固定取最近 200 条：

    findTop200ByMeterIdAndCustomerIdAndOccurredAtGreaterThanEqual...
    ...OccurredAtLessThanOrderByOccurredAtDesc(...)

本步改为：

    Page<UsageEventEntity> findByMeterIdAndCustomerIdAnd
        OccurredAtGreaterThanEqualAndOccurredAtLessThanOrderByOccurredAtDesc(
                UUID meterId, UUID customerId, Instant from, Instant to,
                Pageable pageable);

原有返回 `List` 的方法保留，供已经分页的开放 API 使用，避免同一步改动两条链路。

### 5.2 服务层

Service 返回 `Page<View>`，统一做参数兜底：

    private static PageRequest pageRequest(int page, int size) {
        int safeSize = size < 1 ? 20 : Math.min(size, 100);
        return PageRequest.of(Math.max(page, 0), safeSize);
    }

Service 只负责取数与视图映射，不拼接响应头。

### 5.3 控制器

控制器返回 `ResponseEntity<ApiResponse<List<T>>>`，写入三个响应头：

    private static <T> ResponseEntity<ApiResponse<List<T>>> paged(Page<T> result) {
        return ResponseEntity.ok()
                .header("X-Total-Count", String.valueOf(result.getTotalElements()))
                .header("X-Page", String.valueOf(result.getNumber()))
                .header("X-Page-Size", String.valueOf(result.getSize()))
                .body(ApiResponse.ok(result.getContent()));
    }

注意 `X-Page` 使用 `Page.getNumber()`，Spring Data 的页码从 0 开始。
新增测试第一次运行就抓到了把 `X-Page` 断言成 1 的错误，已改为 0。

## 6. 前端实现

### 6.1 API 客户端

`getTenants`、`getTenantApplications`、`getProducts`、`getSubscriptions`、`getPaymentIntents`、`getInvoices`、`getMeters`、`getUsageEvents`、`getEntitlements`、`getNotificationTemplates` 增加可选参数：

    page = 0,
    size = 20,

并拼入查询串：

    `/admin-api/v1/billing/invoices?customerId=...&page=${page}&size=${size}`

参数有默认值，开发者门户等暂不翻页的调用方不需要修改。

### 6.2 页面状态

每个页面增加页码状态，例如：

    const invoicePage = ref(0);
    const invoicePageSize = 20;

翻页：

    function changeInvoicePage(delta: number): void {
      invoicePage.value = Math.max(0, invoicePage.value + delta);
      void load();
    }

重置规则：

1. 切换租户：租户、应用、产品、订阅、支付、账单、计量、权益、通知页码全部回 0。
2. 切换客户：订阅、支付、账单、权益、用量事件页码回 0。
3. 切换产品：套餐页码回 0。
4. 切换计量项：用量事件页码回 0。
5. 新建记录后：回到第 0 页并重新加载。
6. 查询无结果：页码保持，分页器仍可见，便于返回上一页。

### 6.3 分页器

页面底部提供上一页/下一页与当前页提示：

    <button :disabled="page === 0" @click="changePage(-1)">上一页</button>
    <span>第 {{ page + 1 }} 页</span>
    <button @click="changePage(1)">下一页</button>

暂不根据总数禁用下一页，因为响应头尚未进入 `requestPlatformApi` 的返回值。
这是已知的下一步工作：把响应头解析进统一客户端后，可准确判断末页。

## 7. 新增或修改的文件

后端：

    backend/services/barezen-tenant-service/
    ├── src/main/java/.../tenant/TenantRepository.java
    ├── src/main/java/.../tenant/TenantService.java
    ├── src/main/java/.../application/TenantApplicationRepository.java
    ├── src/main/java/.../web/InternalTenantController.java
    └── src/test/java/.../TenantApiTest.java

    backend/services/barezen-catalog-service/
    ├── src/main/java/.../catalog/CatalogService.java
    ├── src/main/java/.../product/ProductRepository.java
    ├── src/main/java/.../plan/PlanRepository.java
    ├── src/main/java/.../price/PriceRepository.java
    ├── src/main/java/.../web/InternalCatalogController.java
    └── src/test/java/.../CatalogApiTest.java

    backend/services/barezen-subscription-service/
    ├── src/main/java/.../subscription/SubscriptionRepository.java
    ├── src/main/java/.../service/SubscriptionService.java
    ├── src/main/java/.../web/InternalSubscriptionController.java
    └── src/test/java/.../SubscriptionApiTest.java

    backend/services/barezen-payment-service/
    ├── src/main/java/.../intent/PaymentIntentRepository.java
    ├── src/main/java/.../service/PaymentService.java
    ├── src/main/java/.../web/InternalPaymentController.java
    └── src/test/java/.../PaymentApiTest.java

    backend/services/barezen-billing-service/
    ├── src/main/java/.../invoice/InvoiceRepository.java
    ├── src/main/java/.../service/BillingService.java
    ├── src/main/java/.../web/InternalBillingController.java
    └── src/test/java/.../BillingApiTest.java

    backend/services/barezen-usage-service/
    ├── src/main/java/.../meter/MeterRepository.java
    ├── src/main/java/.../event/UsageEventRepository.java
    ├── src/main/java/.../service/UsageService.java
    ├── src/main/java/.../web/InternalUsageController.java
    └── src/test/java/.../UsageApiTest.java

    backend/services/barezen-entitlement-service/
    ├── src/main/java/.../grant/CustomerEntitlementRepository.java
    ├── src/main/java/.../service/EntitlementService.java
    ├── src/main/java/.../web/InternalEntitlementController.java
    └── src/test/java/.../EntitlementApiTest.java

    backend/services/barezen-notification-service/
    ├── src/main/java/.../template/NotificationTemplateRepository.java
    ├── src/main/java/.../service/NotificationService.java
    ├── src/main/java/.../web/InternalNotificationController.java
    └── src/test/java/.../NotificationApiTest.java

前端：

    frontend/packages/api-client/src/index.ts
    frontend/apps/admin-console/src/pages/TenantsPage.vue
    frontend/apps/admin-console/src/pages/CatalogPage.vue
    frontend/apps/admin-console/src/pages/SubscriptionsPage.vue
    frontend/apps/admin-console/src/pages/PaymentsPage.vue
    frontend/apps/admin-console/src/pages/BillingPage.vue
    frontend/apps/admin-console/src/pages/UsagePage.vue
    frontend/apps/admin-console/src/pages/EntitlementsPage.vue
    frontend/apps/admin-console/src/pages/NotificationsPage.vue

## 8. 处理流程

1. 网关校验令牌，把 `/admin-api/v1/...` 重写到服务内部路径。
2. 控制器读取 `page`、`size`。
3. Service 归零负页码、限制页大小。
4. 仓储执行 `LIMIT/OFFSET` 与 `COUNT`。
5. 控制器写入三个响应头，响应体只放当前页数组。
6. 前端维护页码，翻页时带上新页码重新请求。
7. 切换查询主体时先把页码归零，再发起请求。

## 9. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64

    ./mvnw -q -pl \
      backend/services/barezen-tenant-service,\
    backend/services/barezen-catalog-service,\
    backend/services/barezen-subscription-service,\
    backend/services/barezen-payment-service,\
    backend/services/barezen-billing-service,\
    backend/services/barezen-usage-service,\
    backend/services/barezen-entitlement-service,\
    backend/services/barezen-notification-service \
      -am test

    cd frontend
    pnpm --filter @barezen/admin-console build
    pnpm --filter @barezen/api-client test
    pnpm test:e2e

## 10. 预期输出

八个服务模块测试全部通过：

| 模块 | 测试数 | 失败 |
|---|---:|---:|
| tenant | 20 | 0 |
| catalog | 33 | 0 |
| subscription | 36 | 0 |
| payment | 37 | 0 |
| billing | 37 | 0 |
| usage | 24 | 0 |
| entitlement | 33 | 0 |
| notification | 35 | 0 |

合计 255 个测试，0 失败。
管理后台 `vue-tsc` 与 `vite build` 通过，API 客户端 11 个测试通过，
Playwright 冒烟 8 通过、16 跳过、0 失败。

新增断言示例：

- 租户列表 `size=1` 时返回 1 条，`X-Page-Size=1`，`X-Total-Count` 等于实际租户数。
- 同一租户建两个应用，`page=0&size=1` 与 `page=1&size=1` 返回不同应用。
- 用量事件按发生时间倒序，翻页不重复、不遗漏。
- 通知模板按编码正序，`size` 超过 100 时响应头为 100。

## 11. 手工验证

1. 启动基础设施与后端，登录管理后台。
2. 进入“租户”，创建 3 个以上租户，翻页确认列表变化。
3. 打开某租户的开发者应用，确认应用列表独立翻页。
4. 进入“目录”，确认产品列表翻页；打开产品查看套餐。
5. 进入“订阅”“支付”“账单”，输入客户 ID 查询，确认翻页后数据不同。
6. 进入“用量”，加载计量项，查询事件并翻页；切换租户后确认页码回到第 1 页。
7. 进入“权益”，查询客户权益并翻页。
8. 进入“通知”，确认模板列表翻页，且消息列表页码独立。
9. 打开浏览器开发者工具，确认响应头包含三个分页字段。

## 12. 设计取舍

1. 数据库分页而不是内存分页：数据量增长后不会把整表读进 JVM。
2. 响应体保持数组：兼容已有前端，元数据放响应头。
3. 页码与页大小统一兜底：非法参数不会导致 500 或超大查询。
4. 保留旧 `List` 方法：开放 API 已有自己的分页实现，本步不交叉修改。
5. 下一页暂不禁用：需要先把响应头接入统一客户端，留到后续步骤处理。
6. 切换主体必须重置页码：否则会用旧页码查询新租户或新客户，得到空页。

## 13. 对应提交

    f72aa82 feat: 管理端列表分页
