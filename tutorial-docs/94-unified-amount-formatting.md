# 第 94 步：统一前端金额与时间格式化

管理端账单、目录、支付三处各自用 `(amount / 100).toFixed(2)`，
结账页则有零小数与三位小数币种处理；同一金额在不同页面展示不一致，
目录录入也固定乘以 100，JPY 会错 100 倍。本步统一到 shared-utils。

## 1. 共享格式化

`frontend/packages/shared-utils/src/index.ts` 增加：

1. `minorUnitFactor(currency)`：默认 100；零小数币种
   `JPY/KRW/VND/CLP/ISK` 为 1；三位小数币种 `BHD/KWD/JOD/TND` 为 1000。
2. `formatMinorAmount(amount, currency)`：按币种精度换算后用
   `Intl.NumberFormat("zh-CN", { style: "currency" })` 输出；
   非法币种回退为「数值 + 币种代码」。
3. `formatDateTime(value)`：统一本地时间展示，非法时间返回原值。

## 2. 应用替换

1. 管理端账单、目录、支付页的 `formatAmount` 改为调用 `formatMinorAmount`。
2. 目录价格录入按币种换算：`Math.round(yuan * minorUnitFactor(currency))`。
3. 托管结账页删除本地货币集合与格式化函数，复用共享实现；
   `formatAmount` 直接引用 `formatMinorAmount`。

## 3. 测试

1. `shared-utils`、`admin-console`、`hosted-checkout` 构建与类型检查通过。
2. Playwright 冒烟 8 个用例通过。

## 4. 手工验证

1. 目录录入 JPY 1000：保存为 1000 最小单位，列表展示 ¥1,000。
2. 录入 CNY 99.5：保存为 9950，账单与支付页展示 ¥99.50。
3. 结账页金额与支付页金额格式一致。

## 5. 设计取舍

1. 以最小货币单位传输，展示层统一换算，避免浮点误差进入存储。
2. 币种精度集中在 shared-utils，三处页面不再各自维护集合。
3. 结账页保留 `formatAmount` 别名，减少模板改动面。

## 6. 对应提交

    aeeaec2 refactor: 统一前端金额与时间格式化
