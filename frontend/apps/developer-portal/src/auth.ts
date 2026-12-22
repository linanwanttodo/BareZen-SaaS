import type { LoginResponse } from "@barezen/shared-types";
import { refreshLogin } from "@barezen/api-client";
import {
  clearSharedRefreshResult,
  readSharedRefreshResult,
  subscribeSharedRefreshResult,
  withTabLock,
  writeSharedRefreshResult,
} from "@barezen/shared-utils";

const STORAGE_KEY = "barezen.developer.session";
const REFRESH_LOCK = "barezen.developer.refresh";
const REFRESH_RESULT_KEY = "barezen.developer.refresh.result";
const REFRESH_THRESHOLD_MS = 120_000;
const SHARED_RESULT_TTL_MS = 10_000;

// 全局唯一的续期 Promise：路由守卫、外壳定时器与 401 重试共享，
// 避免同一标签页并发使用同一个单次刷新令牌。
let refreshPromise: Promise<void> | null = null;
let generation = 0;

export interface DeveloperSession {
  accessToken: string;
  refreshToken: string;
  displayName: string;
  roles: string[];
  expiresAt: number;
  refreshExpiresAt: number;
}

function toSession(login: LoginResponse): DeveloperSession {
  return {
    accessToken: login.accessToken,
    refreshToken: login.refreshToken,
    displayName: login.displayName,
    roles: login.roles,
    expiresAt: Date.now() + login.expiresIn * 1000,
    refreshExpiresAt: Date.now() + login.refreshExpiresIn * 1000,
  };
}

function storeSession(session: DeveloperSession): void {
  generation += 1;
  sessionStorage.setItem(STORAGE_KEY, JSON.stringify(session));
}

function adoptSharedRefresh(staleRefreshToken: string, startedAt: number): boolean {
  if (generation !== startedAt) {
    return false;
  }
  const shared = readSharedRefreshResult<DeveloperSession>(REFRESH_RESULT_KEY);
  if (!shared || shared.fromRefreshToken !== staleRefreshToken) {
    return false;
  }
  storeSession(shared.session);
  return true;
}

/**
 * 需要续期时发起全局唯一的一次刷新，多标签页通过跨标签页锁与短期结果共享协调。
 */
export async function ensureRefreshed(
  apiBase: string,
  onInvalid: () => void,
): Promise<void> {
  const session = readSession();
  if (!session || session.expiresAt - Date.now() > REFRESH_THRESHOLD_MS) {
    return;
  }
  try {
    await refreshWithCoordination(apiBase);
  } catch {
    onInvalid();
  }
}

/**
 * 强制协调一次刷新（401 重试路径使用）；失败时抛出，由调用方决定是否清会话。
 */
export function refreshSession(apiBase: string): Promise<void> {
  return refreshWithCoordination(apiBase);
}

function refreshWithCoordination(apiBase: string): Promise<void> {
  if (refreshPromise) {
    return refreshPromise;
  }
  const session = readSession();
  if (!session) {
    return Promise.reject(new Error("登录状态已失效"));
  }
  const startedAt = generation;
  const staleRefreshToken = session.refreshToken;
  const run = (async () => {
    if (adoptSharedRefresh(staleRefreshToken, startedAt)) {
      return;
    }
    let outcome: "done" | "invalid" = "done";
    try {
      outcome = await withTabLock(REFRESH_LOCK, async () => {
        if (generation !== startedAt) {
          return "done";
        }
        const latest = readSession();
        if (!latest) {
          return "invalid";
        }
        if (latest.refreshToken !== staleRefreshToken) {
          return "done";
        }
        if (adoptSharedRefresh(staleRefreshToken, startedAt)) {
          return "done";
        }
        try {
          const response = await refreshLogin(apiBase, latest.refreshToken);
          if (generation !== startedAt) {
            return "done";
          }
          const next = toSession(response);
          storeSession(next);
          writeSharedRefreshResult(REFRESH_RESULT_KEY, {
            fromRefreshToken: staleRefreshToken,
            session: next,
            expiresAt: Date.now() + SHARED_RESULT_TTL_MS,
          });
          return "done";
        } catch {
          return "invalid";
        }
      });
    } catch {
      outcome = "invalid";
    }
    if (outcome === "invalid") {
      if (generation === startedAt) {
        clearSession();
      }
      throw new Error("刷新登录状态失败");
    }
  })();
  refreshPromise = run.finally(() => {
    refreshPromise = null;
  });
  return refreshPromise;
}

/**
 * 门户会话只存在当前标签页，关闭标签页即失效；跨标签页只短暂共享续期结果。
 */
export function saveSession(login: LoginResponse): DeveloperSession {
  clearSharedRefreshResult(REFRESH_RESULT_KEY);
  const session = toSession(login);
  storeSession(session);
  return session;
}

export function readSession(): DeveloperSession | null {
  const raw = sessionStorage.getItem(STORAGE_KEY);
  if (!raw) {
    return null;
  }
  try {
    const session = JSON.parse(raw) as DeveloperSession;
    if (!session.accessToken || !session.refreshToken
        || session.refreshExpiresAt <= Date.now()) {
      sessionStorage.removeItem(STORAGE_KEY);
      return null;
    }
    return session;
  } catch {
    sessionStorage.removeItem(STORAGE_KEY);
    return null;
  }
}

export function clearSession(): void {
  generation += 1;
  sessionStorage.removeItem(STORAGE_KEY);
}

subscribeSharedRefreshResult<DeveloperSession>(REFRESH_RESULT_KEY, (shared) => {
  const current = readSession();
  if (current && current.refreshToken === shared.fromRefreshToken) {
    storeSession(shared.session);
  }
});
