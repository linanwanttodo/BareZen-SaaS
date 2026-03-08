import { expect, test } from "@playwright/test";

/**
 * 管理后台冒烟。
 *
 * 网关未启动时页面必须显示错误状态，而不是空白页；
 * 导航只包含两个真实页面。
 */
test("管理后台渲染两个页面且无空白页", async ({ page }) => {
  test.skip(test.info().project.name !== "admin-console", "仅限 admin-console 项目");
  const consoleErrors: string[] = [];
  page.on("console", (message) => {
    if (message.type() === "error") {
      consoleErrors.push(message.text());
    }
  });

  await page.goto("/dashboard");
  await expect(page.locator("h1")).toHaveText("仪表盘");
  // 网关未启动时展示错误状态或真实数据，不允许空白
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/system/services");
  await expect(page.locator("h1")).toHaveText("系统服务");
  await expect(page.locator("main")).not.toBeEmpty();

  // 业务菜单不存在：只有两个导航项
  await expect(page.locator("nav a")).toHaveCount(2);
});
