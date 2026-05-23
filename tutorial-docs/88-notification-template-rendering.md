# 第 88 步：通知模板变量渲染

通知模板此前原样发送，回执正文只能写「金额见 payload」，客户看不到具体金额。
本步支持用 payload 字段渲染模板，并把最小货币单位格式化为可读金额。

## 1. 渲染规则

`NotificationRules.render(template, payloadJson)`：

1. 占位符格式 `{{key}}`，key 允许字母、数字、下划线、点与连字符，最长 50。
2. payload 为 JSON 对象时逐项替换；字段缺失替换为空串。
3. payload 为空或不是 JSON 对象时原样返回模板，避免误删内容。
4. 使用 `Matcher.quoteReplacement`，字段值中的 `$` 与 `\` 不会被当作正则替换。

## 2. 金额格式化

`NotificationRules.formatMinorAmount(amount, currency)`：

1. 金额按最小货币单位存储，默认两位小数。
2. 零小数币种 `JPY/KRW/VND/CLP/ISK` 输出整数。
3. 三位小数币种 `BHD/KWD/JOD/TND` 输出三位。
4. 非数字返回空串，模板渲染为空。

回执类 payload 增加：

1. `amountFormatted`：本次金额。
2. `refundedTotalFormatted`：累计退款金额（退款回执）。

原有 `amount`、`currency` 等原始字段保留，便于排查。

## 3. 模板发送

`NotificationService.sendMessage` 在创建 `NotificationRequest` 前对主题与正文
分别调用 `render`，payload 来自消息记录。模板运营可直接写：

    '我们已收到您的付款：{{amountFormatted}} {{currency}}。感谢使用 BareZen。'

开发种子 `V7__notification_template_render_seed.sql` 用 UPDATE 更新三个回执模板；
不改动已执行的历史种子，避免 Flyway 校验和冲突。

## 4. 测试

`NotificationRulesTest` 新增 2 个用例：

1. `rendersPayloadPlaceholders`：正常替换、缺失字段为空、空 payload 与非 JSON 原样返回。
2. `formatsMinorAmountByCurrency`：CNY 两位、JPY 零位、KWD 三位、非数字为空。

## 5. 执行命令

    export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64
    export PATH="$JAVA_HOME/bin:$PATH"
    ./mvnw -pl backend/services/barezen-notification-service -am test
    ./mvnw verify

## 6. 预期输出

全量 460 个测试通过。

## 7. 手工验证

1. 触发支付成功事件：邮件正文显示 `99.00 CNY` 而不是「见 payload」。
2. 触发退款成功事件：退款金额与累计退款金额都可读。
3. 模板包含未知占位符：渲染为空，不出现原始 `{{...}}`。

## 8. 设计取舍

1. 只做简单占位符替换，不引入模板引擎。当前需求是金额、币种与时间，
   引入 Thymeleaf/Freemarker 会增加依赖与安全面。
2. 未知字段替换为空而不是保留原文，避免客户看到内部占位符。
3. 空 payload 原样返回，兼容手工创建、没有变量的模板。
4. 金额格式化集中在规则类，事件服务只负责把格式化值放进 payload。

## 9. 对应提交

    473bc4a feat: 通知模板支持变量渲染
