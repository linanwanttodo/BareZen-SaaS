import { expect, test } from "@playwright/test";

/**
 * 开发者门户冒烟。
 *
 * 验证工作区布局、两个页面可访问、移动端环境选择器可用。
 */
test("开发者门户渲染工作区与文档页", async ({ page }) => {
  test.skip(test.info().project.name !== "developer-portal", "仅限 developer-portal 项目");
  await page.goto("/workspace");
  await expect(page.locator("h1")).toHaveText("工作区");
  await expect(page.locator("main")).not.toBeEmpty();

  await page.goto("/docs");
  await expect(page.locator("h1")).toHaveText("文档");
  await expect(page.locator("main")).not.toBeEmpty();

  await expect(page.locator("nav a")).toHaveCount(2);
});

test("移动端环境选择器不横向溢出", async ({ page }) => {
  test.skip(test.info().project.name !== "developer-portal", "仅限 developer-portal 项目");
  await page.setViewportSize({ width: 360, height: 800 });
  await page.goto("/workspace");
  await expect(page.locator("h1")).toHaveText("工作区");

  const body = await page.locator("body").evaluate((element) => ({
    scrollWidth: element.scrollWidth,
    clientWidth: element.clientWidth,
  }));
  expect(body.scrollWidth).toBeLessThanOrEqual(body.clientWidth);
});

test("开发者门户登录页渲染表单", async ({ page }) => {
  test.skip(test.info().project.name !== "developer-portal", "仅限 developer-portal 项目");
  await page.goto("/login");
  await expect(page.getByRole("heading", { name: "登录开发者门户" })).toBeVisible();
  await expect(page.getByLabel("邮箱")).toBeVisible();
  await expect(page.getByLabel("密码")).toBeVisible();
  await expect(page.locator("main")).toHaveCount(0);
});
