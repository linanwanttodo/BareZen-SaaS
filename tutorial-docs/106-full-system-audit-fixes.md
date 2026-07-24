# 第 106 步：全系统审计修复

对整个仓库（不只最近变更）做九维并行审计：资金、安全、事件、数据与并发、
业务状态机、前端、部署运维、文档可复现性、最近修复自检。每条发现由两个
独立怀疑者（可复现视角、影响视角）分别验证，双确认才进入修复清单。
共确认约 40 条去重后的问题，本步按域分批修复并逐项提交。

## 1. 部署链路（全新部署可复现性）

1. `init/01-databases.sh` 的 heredoc 定界符未加引号，shell 会把 SQL 里的
   `DO $$` 展开成 PID，全新数据卷初始化必失败。改为引号定界 + psql 变量
   传口令。教程写作后又经真实 PostgreSQL 16 容器复测，发现 psql 变量替换
   不作用于 dollar-quote 块内部（`CREATE ROLE ... PASSWORD :'var'` 在
   `DO $$` 内报语法错误），最终改为块外 `SELECT format('... PASSWORD %L',
   :'db_password') \gexec`，并在真实容器中用含特殊字符的口令完整跑通：
   10 个库与角色全部创建，登录验证通过。反斜杠续行在 psql -f 文件里
   不支持，改为单行命令。
2. 生产 compose 从未向网关注入 `BAREZEN_PLATFORM_API_BASE/DOCS_URL`，
   启动守卫按生产校验直接拒绝启动。补 `:?` 强制注入。
3. DEPLOYMENT 列出的支付渠道/Webhook 环境变量从未被 compose 转发，
   设置后被静默忽略。基础 compose 补全 payment-service 与
   webhook-service 的转发行。
4. `.env.example` 与文档同步新变量。

提交：c3a8186、28c5d89。

## 2. 资金路径：退款与续费的重复使用防护

1. 退款状态未知被记成 FAILED 会释放可退额度，同一笔钱可退两次。
   新增 `UNKNOWN` 状态：渠道查询超时、查无记录超过等待期时置 UNKNOWN，
   额度保持冻结、不发失败事件、不自动重试，等待人工核对；明确失败仍走
   FAILED（不占额度、可安全重试）。可退额度计算把 UNKNOWN 与 PENDING
   一并计入。
2. 续费只按「本订阅最近一次支付引用」去重：同一笔成功支付可用于反复顺延
   周期，也可用于续费多个订阅。修复：
   - 订阅落库 `renewed_payment_references`（V10 迁移，存量按最近引用回填），
     历史用过的支付引用不得再次续费本订阅；
   - 续费完成后把支付意图 `linkSubscription` 绑定到本订阅，支付服务对
     「意图已关联其他订阅」返回 409，一次支付不能再续第二个订阅。
3. `syncIntent` 把已退款（PARTIALLY_REFUNDED/REFUNDED）的支付改回
   SUCCEEDED 并重复发布成功事件。终态守卫覆盖两个退款状态。
4. 重复 `initiate` 覆盖渠道会话引用，旧会话已支付时回调 404。已有渠道
   引用时禁止换引用重新发起。
5. 并发同幂等键创建支付意图在 PostgreSQL 上必然 500：唯一约束冲突中止
   当前事务，同事务回查必然失败。回查移入独立事务（`ReadCommittedQueries`），
   回查不到时返回 400 请重试。
6. 微信通知按 `payer_total` 入账，有优惠时与订单金额不一致被判冲突。
   改为优先按订单 `total` 入账。
7. 全额退款账单冲正不按退款单号幂等，且按「金额匹配最近 PAID 账单」会把
   同价多周期中的错误账期冲正。账单落 `refunded_refund_id`（V4 迁移），
   同一退款重复投递幂等返回；事件消费者把 `refundId` 传入。

提交：d3bdea8。

## 3. 业务状态机

1. 逾期续费把「起订日锚点」套到续费当天：月付可只有 1 天或长达 60 天。
   提前续费仍按锚点对齐起订日；逾期续费从当天起算完整周期。
2. 试用（TRIALING）订阅的周期末取消不生效：到期处理只对 ACTIVE 检查
   计划取消。抽取 `shouldCancelAtPeriodEnd`，TRIALING 同样到期取消；
   PAUSED 的周期在恢复时顺延，暂停期间不执行。
3. 提前续费后暂停/恢复只恢复「最新」权益行：多周期行并存时改错对象。
   恢复事件携带 `periodStartBeforePause`，恢复只处理暂停前周期起点一致的行；
   已被退款撤销（REVOKED）的权益行不复活，缺行时按新周期新建。
4. 客户更新是全列 UPDATE 且无锁：并发改名会覆盖刚发生的停用。
   更新改为悲观行锁读取。

提交：c5afbd3、dceb54c。

## 4. 身份与安全

1. 角色权限整体替换先删后插在同一事务中未落删除即插入，重叠集合触发
   唯一约束 (role_id, permission_id) 冲突 500。改为按新旧差集分别删除
   后 flush 再插入。
2. 登录方法开启外层事务，内部 REQUIRES_NEW 写审计记录需要第二个连接，
   连接池 5 连接在并发登录时耗尽挂起。登录方法移除 `@Transactional`：
   路径内只有读查询与令牌签发，审计记录自身已是独立事务。
3. 登录记录查询 `findByUserIdOrderByCreatedAtDesc(UUID, Instant)` 的
   since 参数被 Spring Data 派生查询忽略（不是实体属性），返回全部历史。
   改为显式 `@Query` 的 `findRecentByUserId`。

提交：a9071f2、28c5d89。

## 5. 消息与事件

1. 已停用端点的 RETRYING 投递永远无法投出，却占据每轮重试扫描的前 20 位，
   其他投递被饿死。重试时发现端点停用，直接条件更新为 EXHAUSTED
   （附「端点已停用」错误文案）。
2. 通知消费只按「该事件是否已有消息」去重：之前 FAILED 的消息被 ACK 后
   永不补发。四个回执服务改为：存在且 FAILED 时重投触发一次补发，
   其他状态按幂等跳过。

提交：23c4dce、f5ebe30。

## 6. 数据与分页

用量事件与开放权益分页只按时间/周期单列排序，同一时刻/同一周期多行
跨请求翻页重复或漏行。两个查询改为「排序列倒序 + 主键升序」稳定排序，
开放权益内存分页同样受益。

提交：91392bc。

## 7. 前端

1. 账单添加明细无提交中保护：重复点击重复写入明细抬高总额。
   加 `lineSubmitting` 与禁用态。
2. 权益授权额度输入框 `type=number min=1`：留空被浏览器提交为空而
   `v-model.number` 变 0，语义变成「额度 0」而不是「不限量」。
   改为文本输入 + 显式校验：空串提交 null（不限量），非法值就地报错。
3. 权益消费按钮无提交中保护：双击重复扣减配额。加 `consumeSubmitting`。
4. 退款/创建支付每次提交生成新幂等键：请求超时后重试会重复退款。
   退款幂等键改为 `refund-<intentId>-<amount>` 派生；创建支付按表单输入
   派生并在页面内保持。
5. 开发者门户缺定时续期：工作区停留超过 15 分钟操作被强制登出。
   移植管理台的 `ensureRefreshed` 单飞刷新与 30 秒外壳定时器。
6. 通知页切换租户或新建消息后不重置页码，停留在旧租户的空页。
   查询表单提交走 `search`：重置两个页码再加载；新建消息后回到第一页。

提交：cc62719。

## 8. 基础设施：Nacos 认证与告警投递

1. 生产部署 Nacos 仍以认证关闭运行：新增 `nacos-prod.properties`
   （`nacos.core.auth.enabled=true`），生产覆盖文件挂载它并强制注入
   身份标识与凭据（`:?` 必填）；全部 12 个服务的 application.yml 与
   compose 接线 `SPRING_CLOUD_NACOS_USERNAME/PASSWORD`，dev 默认为空
   不影响本地。
2. 告警规则没有任何投递路径：新增 Alertmanager 服务（127.0.0.1:9093），
   Prometheus 配置 alerting 段；路由按 severity 分流，critical 走
   `BAREZEN_ALERT_WEBHOOK_URL` webhook（compose 启动时 envsubst 渲染，
   未配置时落到占位端点，UI 仍可查看）。注意 envsubst 不支持
   `${VAR:-default}` 形式，默认值在 entrypoint shell 里先赋好再渲染。
3. DEPLOYMENT 已知限制补充：定时任务为单实例设计，多实例部署前需要
   分布式锁或任务认领（webhook 投递已有原子认领，不受影响）。

提交：18ab5ca。

## 对应提交

| 提交 | 说明 |
|---|---|
| c3a8186 | fix: 生产 compose 注入网关地址并转发支付配置 |
| d3bdea8 | fix: 退款与续费的重复使用防护 |
| c5afbd3 | fix: 试用订阅周期末取消生效 |
| a9071f2 | fix: 角色权限替换先删后插避免约束冲突 |
| 28c5d89 | fix: 登录免外层事务与初始化脚本验证 |
| f5ebe30 | fix: 失败通知重投时补发一次 |
| 23c4dce | fix: 停用端点的投递直接进入耗尽 |
| cc62719 | fix: 管理台重复提交与额度输入防护 |
| dceb54c | fix: 客户更新加行锁防状态覆盖 |
| 91392bc | fix: 用量与权益分页排序加平局判定 |
| 18ab5ca | feat: Nacos 生产认证与告警投递链路 |
