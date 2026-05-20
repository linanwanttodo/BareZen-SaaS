import { expect, test } from "@playwright/test";

/**
 * 托管结账冒烟。
 *
 * 验证独立布局、无效 Session 状态、不存在的合法格式 Session，
 * 以及 360px 移动端可用性。不收集任何支付信息。
 */
test("结账页显示无效 Session 或环境错误状态", async ({ page }) => {
  test.skip(test.info().project.name !== "hosted-checkout", "仅限 hosted-checkout 项目");

  await page.goto("/checkout");
  // 网关未启动时显示环境错误状态；网关可用时显示无效 Session
  await expect(
    page.getByText("Session 无效或已过期").or(page.getByText("结账环境加载失败")),
  ).toBeVisible();
  await expect(page.getByText(/价格|金额|¥|\$/)).toHaveCount(0);
});

test("不存在的合法格式 Session 显示无效状态", async ({ page }) => {
  test.skip(test.info().project.name !== "hosted-checkout", "仅限 hosted-checkout 项目");

  await page.goto("/checkout/00000000-0000-4000-8000-000000000000");
  // 网关未启动时显示环境错误状态；网关可用时按 404 显示 Session 无效
  await expect(
    page.getByText("Session 无效或已过期").or(page.getByText("结账会话加载失败", { exact: true })),
  ).toBeVisible();
  await expect(page.locator("input[type=tel], input[autocomplete=cc-number]")).toHaveCount(0);
  await expect(page.getByText(/价格|金额|¥|\$/)).toHaveCount(0);
});

test("360px 视口无横向溢出", async ({ page }) => {
  test.skip(test.info().project.name !== "hosted-checkout", "仅限 hosted-checkout 项目");

  await page.setViewportSize({ width: 360, height: 800 });
  await page.goto("/checkout/00000000-0000-4000-8000-000000000000");
  await expect(page.locator(".checkout__card, .bz-state").first()).toBeVisible();

  const body = await page.locator("body").evaluate((element) => ({
    scrollWidth: element.scrollWidth,
    clientWidth: element.clientWidth,
  }));
  expect(body.scrollWidth).toBeLessThanOrEqual(body.clientWidth);
});
