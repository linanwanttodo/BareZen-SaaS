import { expect, test } from "@playwright/test";

/**
 * 托管结账冒烟。
 *
 * 验证独立布局、无效 Session 状态、不存在的合法格式 Session，
 * 以及 360px 移动端可用性。不收集任何支付信息。
 */
test("结账页无 Session 时显示无效状态", async ({ page }) => {
  test.skip(test.info().project.name !== "hosted-checkout", "仅限 hosted-checkout 项目");

  await page.goto("/checkout");
  // 无 Session 不发起请求，直接进入无效状态
  await expect(page.getByText("Session 无效或已过期")).toBeVisible();
  await expect(page.getByText(/价格|金额|¥|\$/)).toHaveCount(0);
});

test("不存在的合法格式 Session 显示无效状态", async ({ page }) => {
  test.skip(test.info().project.name !== "hosted-checkout", "仅限 hosted-checkout 项目");

  // 会话查询固定返回 404，覆盖状态机的 COMMON_NOT_FOUND 分支
  await page.route("**/platform-api/v1/checkout/sessions/*", (route) => route.fulfill({
    status: 404,
    contentType: "application/json",
    body: JSON.stringify({
      data: null,
      error: {
        code: "COMMON_NOT_FOUND",
        message: "结账会话不存在",
        traceId: null,
        timestamp: new Date().toISOString(),
        details: {},
      },
    }),
  }));

  await page.goto("/checkout/00000000-0000-4000-8000-000000000000");
  await expect(page.getByText("Session 无效或已过期")).toBeVisible();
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
