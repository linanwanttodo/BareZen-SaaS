import { describe, expect, it } from "vitest";
import { PlatformApiError } from "@barezen/shared-utils";
import { toApiFailureState } from "../src/pages/apiFailureState";

/**
 * 平台接口失败文案：403 说权限，其他错误保留后端信息，断网说网络。
 */
describe("toApiFailureState", () => {
  const forbiddenError = new PlatformApiError({
    code: "COMMON_FORBIDDEN",
    message: "需要平台管理员权限",
    traceId: null,
    timestamp: "2026-11-29T00:00:00Z",
    details: null,
  }, 403);

  it("returns the permission wording on 403", () => {
    expect(toApiFailureState(forbiddenError)).toEqual({
      forbidden: true,
      message: "当前账号未授予平台管理员角色",
    });
  });

  it("keeps the backend message for unified API errors", () => {
    const error = new PlatformApiError({
      code: "COMMON_INTERNAL_ERROR",
      message: "服务器内部错误",
      traceId: null,
      timestamp: "2026-11-29T00:00:00Z",
      details: null,
    }, 500);

    expect(toApiFailureState(error)).toEqual({
      forbidden: false,
      message: "服务器内部错误",
    });
  });

  it("uses the unavailable wording when the response is not a unified error", () => {
    const error = new PlatformApiError({
      code: "COMMON_UPSTREAM_ERROR",
      message: "请求失败: HTTP 503",
      traceId: null,
      timestamp: "2026-11-29T00:00:00Z",
      details: null,
    }, 503);

    expect(toApiFailureState(error)).toEqual({
      forbidden: false,
      message: "平台服务暂时不可用，请稍后重试",
    });
  });

  it("falls back to the network wording when no response arrives", () => {
    expect(toApiFailureState(new TypeError("Failed to fetch"))).toEqual({
      forbidden: false,
      message: "无法连接平台服务，请检查网络后重试",
    });
  });
});