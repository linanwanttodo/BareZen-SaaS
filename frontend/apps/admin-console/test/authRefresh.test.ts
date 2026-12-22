// @vitest-environment jsdom
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { withTabLock } from "@barezen/shared-utils";

vi.mock("@barezen/api-client", () => ({
  refreshLogin: vi.fn(),
}));

import { refreshLogin } from "@barezen/api-client";
import { ensureRefreshed, readSession, refreshSession, saveSession } from "../src/auth";
import type { LoginResponse } from "@barezen/shared-types";

const refreshMock = vi.mocked(refreshLogin);
const SESSION_KEY = "barezen.admin.session";
const RESULT_KEY = "barezen.admin.refresh.result";

function loginResponse(accessToken: string, refreshToken: string): LoginResponse {
  return {
    accessToken,
    refreshToken,
    tokenType: "Bearer",
    expiresIn: 60,
    refreshExpiresIn: 3600,
    userId: "2f1c4a1e-0000-4000-8000-000000000001",
    displayName: "管理员",
    roles: ["ADMIN"],
  };
}

function sessionJson(accessToken: string, refreshToken: string): string {
  return JSON.stringify({
    accessToken,
    refreshToken,
    displayName: "管理员",
    roles: ["ADMIN"],
    expiresAt: Date.now() + 60_000,
    refreshExpiresAt: Date.now() + 3_600_000,
  });
}

describe("admin auth 跨标签页续期", () => {
  beforeEach(() => {
    sessionStorage.clear();
    localStorage.clear();
    refreshMock.mockReset();
  });

  afterEach(() => {
    sessionStorage.clear();
    localStorage.clear();
    vi.restoreAllMocks();
  });

  it("copied tab adopts another tab refresh result without reusing refresh token", async () => {
    refreshMock.mockResolvedValue(loginResponse("new-access", "new-refresh"));
    saveSession(loginResponse("old-access", "old-refresh"));
    const staleCopy = sessionStorage.getItem(SESSION_KEY);
    expect(staleCopy).not.toBeNull();

    let firstInvalidated = false;
    await ensureRefreshed("http://api", () => {
      firstInvalidated = true;
    });

    expect(refreshMock).toHaveBeenCalledTimes(1);
    expect(refreshMock).toHaveBeenCalledWith("http://api", "old-refresh");
    expect(firstInvalidated).toBe(false);
    expect(readSession()?.refreshToken).toBe("new-refresh");

    // 模拟复制出来的另一个标签页：sessionStorage 里仍是旧令牌
    sessionStorage.setItem(SESSION_KEY, staleCopy as string);
    let copiedInvalidated = false;
    await ensureRefreshed("http://api", () => {
      copiedInvalidated = true;
    });

    expect(refreshMock).toHaveBeenCalledTimes(1);
    expect(copiedInvalidated).toBe(false);
    expect(readSession()?.accessToken).toBe("new-access");
    expect(readSession()?.refreshToken).toBe("new-refresh");
  });

  it("adopts refresh result broadcast to other tabs through storage event", async () => {
    sessionStorage.setItem(SESSION_KEY, sessionJson("old-access", "old-refresh"));
    const result = {
      fromRefreshToken: "old-refresh",
      session: JSON.parse(sessionJson("new-access", "new-refresh")),
      expiresAt: Date.now() + 10_000,
    };
    localStorage.setItem(RESULT_KEY, JSON.stringify(result));

    window.dispatchEvent(new StorageEvent("storage", {
      key: RESULT_KEY,
      newValue: JSON.stringify(result),
    }));

    expect(readSession()?.accessToken).toBe("new-access");
    expect(readSession()?.refreshToken).toBe("new-refresh");
  });

  it("coalesces concurrent refresh requests in one tab", async () => {
    let resolveRefresh: (value: LoginResponse) => void = () => undefined;
    refreshMock.mockImplementation(() => new Promise<LoginResponse>((resolve) => {
      resolveRefresh = resolve;
    }));
    saveSession(loginResponse("old-access", "old-refresh"));

    const first = ensureRefreshed("http://api", () => undefined);
    const second = refreshSession("http://api");
    await Promise.resolve();
    expect(refreshMock).toHaveBeenCalledTimes(1);

    resolveRefresh(loginResponse("new-access", "new-refresh"));
    await Promise.all([first, second]);
    expect(refreshMock).toHaveBeenCalledTimes(1);
    expect(readSession()?.refreshToken).toBe("new-refresh");
  });

  it("clears session and notifies caller when refresh fails", async () => {
    refreshMock.mockRejectedValue(new Error("refresh token 已失效"));
    saveSession(loginResponse("old-access", "old-refresh"));

    let invalidated = false;
    await ensureRefreshed("http://api", () => {
      invalidated = true;
    });

    expect(invalidated).toBe(true);
    expect(readSession()).toBeNull();

    sessionStorage.setItem(SESSION_KEY, sessionJson("old-access", "old-refresh"));
    await expect(refreshSession("http://api")).rejects.toThrow("刷新登录状态失败");
    expect(readSession()).toBeNull();
  });

  it("serializes tasks sharing the same cross-tab lock", async () => {
    let active = 0;
    let maxActive = 0;
    const task = () => withTabLock("test.refresh.lock", async () => {
      active += 1;
      maxActive = Math.max(maxActive, active);
      await new Promise((resolve) => {
        setTimeout(resolve, 30);
      });
      active -= 1;
    });

    await Promise.all([task(), task()]);

    expect(maxActive).toBe(1);
  });
});
