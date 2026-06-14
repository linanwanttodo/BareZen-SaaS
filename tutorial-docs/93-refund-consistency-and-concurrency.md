# 第 93 步：退款一致性、停用客户与并发修复

本轮评估确认五类问题：退款在渠道成功后落库失败会丢失记录并可重复退款、
停用客户仍可结账、通知模板渲染异常导致消息卡在 SENDING、Webhook 并发轮换
静默覆盖、租户页面加载竞态。本步逐一修复。

## 1. 退款预登记

原流程在数据库事务内调用渠道退款，成功后再 `saveAndFlush`。若落库失败，
事务回滚导致本地没有退款记录，但渠道已退款；再次调用会重复退款。

修复：

1. 新增 `RefundRegistrationService.reserve`，用
   `@Transactional(propagation = REQUIRES_NEW)` 在调用渠道前落一条
   `FAILED` 记录，`lastError=渠道退款处理中`，`nextRetryAt=30 秒后`。
2. 渠道成功后主事务把记录更新为 `SUCCEEDED`。
3. 若主事务失败或进程崩溃，预登记记录仍在，退款重试调度器会用同一退款号
   重放；渠道按退款号幂等，不会重复退款。
4. 渠道失败时既有 `RefundFailureRecorder` 复用同一记录并更新错误与退避。

## 2. 停用客户拦截

`CustomerStatus.DISABLED` 此前只是展示字段。修复：

1. 创建结账会话时校验客户为 `ACTIVE`，否则 409。
2. 完成结账（非支付成功回填路径）时再次校验。
3. 公开结账支付 `CheckoutService.pay` 在发起支付前调用
   `requireActiveCustomer`，阻止停用客户支付已存在的 OPEN 会话。

## 3. 通知渲染空值与失败落库

1. `NotificationRules.render` 对 payload JSON 字面量 `null` 返回模板原文，
   不再抛空指针。
2. `NotificationService.sendMessage` 把主题与正文渲染放进独立 try；
   渲染异常时把消息标记 `FAILED`、错误为「通知模板渲染失败」，
   不再让异常逃逸导致 500 与消息卡在 `SENDING`。

## 4. Webhook 轮换乐观锁

1. `webhook_endpoints` 增加 `version` 列，实体加 `@Version`。
2. 并发轮换时后提交者抛 `OptimisticLockingFailureException`，
   服务转换为 409「端点已被其他操作更新，请重试」，
   避免两个管理员都收到 200 但只有一个密钥有效。

## 5. 租户页面加载竞态

`TenantsPage` 的应用与成员加载增加请求序号：快速切换租户时，
旧响应被丢弃；加载函数显式接收租户 ID，不再在响应返回时读取当前选中租户。

## 6. 测试

1. `SubscriptionApiTest` 新增 2 个用例：停用客户创建会话 409、
   停用客户完成既有 OPEN 会话 409。
2. `RefundRegistrationServiceTest` 新增 2 个用例：预登记为可重试失败态、
   同幂等键复用已有记录。
3. `NotificationRulesTest` 增加 payload 为 `null` 的断言。
4. `PaymentCallbackValidationTest` 适配新构造器。

全量 466 个测试通过，前端构建与 e2e 冒烟通过。

## 7. 手工验证

1. 停用客户后创建结账会话：409；已存在的 OPEN 会话完成：409。
2. 创建通知消息 payload 为 `null` 并发送：消息标记失败，正文原样发出。
3. 两个请求并发轮换同一端点：一个 200，一个 409。
4. 快速切换租户：成员与应用列表始终对应最后选中的租户。

## 8. 设计取舍

1. 预登记使用 `FAILED` 状态而不是新增 `PENDING`：复用既有重试调度，
   用「渠道退款处理中」区分；代价是短暂展示为失败。
2. 停用客户同时拦截创建、完成与支付三个入口，避免绕过。
3. 渲染失败按发送失败处理，保证消息状态机闭环。
4. 乐观锁而不是悲观锁：轮换是低频操作，冲突时让调用方重试即可。
5. 前端用请求序号而不是取消请求：改动小，足以避免旧响应覆盖。

> 后续第 98 步把这里的预登记方案升级为完整退款状态机与渠道对账，
> `RefundRegistrationService` 已被 `RefundStateService` 取代。

## 9. 对应提交

    88f1b5c fix: 停用客户不能创建或完成结账
    47c9222 fix: 退款调用渠道前预登记可重试记录
    68ca30f fix: 通知模板渲染空值与失败落库
    62b7b7b fix: Webhook 密钥轮换并发冲突返回 409
    6ecb5ea fix: 租户页面加载增加竞态保护
