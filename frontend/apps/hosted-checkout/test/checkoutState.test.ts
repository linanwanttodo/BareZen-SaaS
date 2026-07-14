import { describe, expect, it } from "vitest";
import { PlatformApiError } from "@barezen/shared-utils";
import { mapSessionLoadError, resolveSessionPageState } from "../src/pages/checkoutState";

/**
 * 结账页加载状态机：会话状态与加载失败到页面状态、提示文案的每个分支。
 */
describe("resolveSessionPageState", () => {
  it("OPEN 状态进入可支付", () => {
    expect(resolveSessionPageState("OPEN")).toBe("ready");
  });

  it("COMPLETED 状态进入已完成", () => {
    expect(resolveSessionPageState("COMPLETED")).toBe("completed");
  });

  it("其余会话状态按已过期处理", () => {
    expect(resolveSessionPageState("EXPIRED")).toBe("expired");
    expect(resolveSessionPageState("PAUSED")).toBe("expired");
    expect(resolveSessionPageState("UNKNOWN")).toBe("expired");
  });
});

describe("mapSessionLoadError", () => {
  const apiError = (code: string, message: string) => {
    const error = new PlatformApiError({
      code,
      message,
      traceId: null,
      timestamp: "2026-11-29T00:00:00Z",
      details: null,
    }, 500);
    return error;
  };

  it("资源不存在按无效会话处理，不显示错误文案", () => {
    const mapped = mapSessionLoadError(apiError("COMMON_NOT_FOUND", "结账会话不存在"));

    expect(mapped.pageState).toBe("invalid");
    expect(mapped.message).toBe("");
  });

  it("会话冲突按已过期处理并保留后端文案", () => {
    const mapped = mapSessionLoadError(apiError("COMMON_CONFLICT", "结账会话已过期"));

    expect(mapped.pageState).toBe("expired");
    expect(mapped.message).toBe("结账会话已过期");
  });

  it("依赖服务不可用使用固定文案", () => {
    const mapped = mapSessionLoadError(apiError("COMMON_SERVICE_UNAVAILABLE", "内部错误"));

    expect(mapped.pageState).toBe("error");
    expect(mapped.message).toBe("结账依赖服务暂时不可用，请稍后重试。");
  });

  it("其余统一错误透出后端信息", () => {
    const mapped = mapSessionLoadError(apiError("COMMON_INTERNAL_ERROR", "服务器内部错误"));

    expect(mapped.pageState).toBe("error");
    expect(mapped.message).toBe("服务器内部错误");
  });

  it("非统一错误响应使用固定文案", () => {
    const mapped = mapSessionLoadError(apiError("COMMON_UPSTREAM_ERROR", "请求失败: HTTP 502"));

    expect(mapped.pageState).toBe("error");
    expect(mapped.message).toBe("结账依赖服务暂时不可用，请稍后重试。");
  });

  it("网络错误使用通用提示", () => {
    const mapped = mapSessionLoadError(new TypeError("fetch failed"));

    expect(mapped.pageState).toBe("error");
    expect(mapped.message).toBe("结账会话加载失败，请稍后重试。");
  });
});
