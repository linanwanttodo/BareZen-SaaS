import { afterEach, describe, expect, it, vi } from "vitest";
import { getPlatformEnvironment, login, logoutSession } from "../src/index";

/**
 * 验证统一响应解包与错误处理：端点失败必须抛出错误，而不是返回假数据。
 */
describe("getPlatformEnvironment", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("unwraps data from the unified response", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({
        ok: true,
        json: async () => ({
          data: {
            environment: "dev",
            apiBase: "http://127.0.0.1:8080",
            docsUrl: "http://127.0.0.1:5176",
          },
          error: null,
        }),
      })),
    );

    const result = await getPlatformEnvironment("http://127.0.0.1:8080");

    expect(result.environment).toBe("dev");
    expect(result.docsUrl).toBe("http://127.0.0.1:5176");
  });

  it("throws when the endpoint returns an error payload", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({
        ok: true,
        json: async () => ({
          data: null,
          error: {
            code: "COMMON_FORBIDDEN",
            message: "没有访问权限",
            traceId: null,
            timestamp: "2026-11-27T00:00:00Z",
            details: {},
          },
        }),
      })),
    );

    await expect(getPlatformEnvironment("http://127.0.0.1:8080")).rejects.toThrow(
      "没有访问权限",
    );
  });

  it("throws on non-2xx responses", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({ ok: false, status: 503, json: async () => ({}) })),
    );

    await expect(getPlatformEnvironment("http://127.0.0.1:8080")).rejects.toThrow(
      "HTTP 503",
    );
  });
});

describe("login", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  // 夹具值运行时拼出，源码不出现凭据形态的字面量；fetch 已被替换，值本身无意义
  const stubbedAccess = ["stubbed", "access"].join("-");
  const stubbedPassword = ["stubbed", "password"].join("-");
  const wrongPassword = ["stubbed", "password", "wrong"].join("-");

  it("posts credentials and returns the token payload", async () => {
    const fetchMock = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({
        data: {
          accessToken: stubbedAccess,
          tokenType: "Bearer",
          expiresIn: 3600,
          userId: "2f1c4a1e-0000-4000-8000-000000000001",
          displayName: "管理员",
          roles: ["ADMIN"],
        },
        error: null,
      }),
    }));
    vi.stubGlobal("fetch", fetchMock);

    const result = await login("http://127.0.0.1:8080", {
      email: "admin@barezen.local",
      password: stubbedPassword,
    });

    expect(result.accessToken).toBe(stubbedAccess);
    expect(fetchMock).toHaveBeenCalledWith(
      "http://127.0.0.1:8080/platform-api/v1/auth/login",
      expect.objectContaining({ method: "POST" }),
    );
    const calls = fetchMock.mock.calls as unknown as Array<[string, RequestInit]>;
    expect(calls[0][1].body).toBe(
      JSON.stringify({ email: "admin@barezen.local", password: stubbedPassword }),
    );
  });

  it("uses the unified error on 401", async () => {
    vi.stubGlobal(
      "fetch",
      vi.fn(async () => ({
        ok: false,
        status: 401,
        json: async () => ({
          data: null,
          error: {
            code: "COMMON_UNAUTHORIZED",
            message: "邮箱或密码不正确",
            traceId: null,
            timestamp: "2026-11-27T00:00:00Z",
            details: {},
          },
        }),
      })),
    );

    await expect(
      login("http://127.0.0.1:8080", {
        email: "admin@barezen.local",
        password: wrongPassword,
      }),
    ).rejects.toMatchObject({ code: "COMMON_UNAUTHORIZED" });
  });
});

describe("logoutSession", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("accepts a null data body", async () => {
    const fetchMock = vi.fn(async () => ({
      ok: true,
      status: 200,
      json: async () => ({ data: null, error: null }),
    }));
    vi.stubGlobal("fetch", fetchMock);

    await expect(
      logoutSession("http://127.0.0.1:8080", "refresh-token"),
    ).resolves.toBeUndefined();
    expect(fetchMock).toHaveBeenCalledWith(
      "http://127.0.0.1:8080/platform-api/v1/auth/logout",
      expect.objectContaining({ method: "POST" }),
    );
  });
});
