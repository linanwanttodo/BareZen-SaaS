import { afterEach, describe, expect, it, vi } from "vitest";
import { getServiceStatus } from "../src/index";
import { PlatformApiError, isForbiddenError } from "@barezen/shared-utils";

/**
 * 服务状态接口错误传播：平台管理员权限不足要与断网区分。
 */
describe("getServiceStatus", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("keeps the backend message and marks 403 as forbidden", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({
        ok: false,
        status: 403,
        json: async () => ({
          data: null,
          error: {
            code: "COMMON_FORBIDDEN",
            message: "需要平台管理员权限",
            traceId: null,
            timestamp: "2026-11-29T00:00:00Z",
            details: {},
          },
        }),
      })),
    );

    const error = await getServiceStatus("http://127.0.0.1:8080", "token")
      .catch((caught) => caught);

    expect(error).toBeInstanceOf(PlatformApiError);
    expect(isForbiddenError(error)).toBe(true);
    expect((error as PlatformApiError).message).toBe("需要平台管理员权限");
  });

  it("still marks a 403 without a unified body as forbidden", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({ ok: false, status: 403, json: async () => "禁止访问" })),
    );

    const error = await getServiceStatus("http://127.0.0.1:8080")
      .catch((caught) => caught);

    expect(isForbiddenError(error)).toBe(true);
  });

  it("does not mark a network failure as forbidden", async () => {
    vi.stubGlobal("fetch", vi.fn(async () => {
      throw new TypeError("Failed to fetch");
    }));

    const error = await getServiceStatus("http://127.0.0.1:8080")
      .catch((caught) => caught);

    expect(isForbiddenError(error)).toBe(false);
    expect(error).toBeInstanceOf(TypeError);
  });
});