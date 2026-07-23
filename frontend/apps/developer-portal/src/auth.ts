import type { LoginResponse } from "@barezen/shared-types";
import { refreshLogin } from "@barezen/api-client";

const STORAGE_KEY = "barezen.developer.session";
let generation = 0;

// 全局唯一的续期 Promise：路由守卫与外壳定时器共享，
// 避免两个调用方并发用同一个单次刷新令牌，导致其中一方 401 被登出。
let refreshPromise: Promise<void> | null = null;

/**
 * 需要续期时发起全局唯一的一次刷新。
 * 已有进行中的续期直接复用；完成或失败后 Promise 清空。
 */
export function ensureRefreshed(
  apiBase: string,
  onInvalid: () => void,
): Promise<void> {
  const session = readSession();
  if (!session || session.expiresAt - Date.now() > 120_000) {
    return Promise.resolve();
  }
  if (!refreshPromise) {
    const startedAt = generation;
    refreshPromise = refreshLogin(apiBase, session.refreshToken)
      .then((response) => {
        if (generation === startedAt) {
          saveSession(response);
        }
      })
      .catch(() => {
        clearSession();
        onInvalid();
      })
      .finally(() => {
        refreshPromise = null;
      });
  }
  return refreshPromise;
}

export interface DeveloperSession {
  accessToken: string;
  refreshToken: string;
  displayName: string;
  roles: string[];
  expiresAt: number;
  refreshExpiresAt: number;
}

/**
 * 门户会话只存在当前标签页，关闭标签页即失效。
 */
export function saveSession(login: LoginResponse): DeveloperSession {
  generation += 1;
  const session: DeveloperSession = {
    accessToken: login.accessToken,
    refreshToken: login.refreshToken,
    displayName: login.displayName,
    roles: login.roles,
    expiresAt: Date.now() + login.expiresIn * 1000,
    refreshExpiresAt: Date.now() + login.refreshExpiresIn * 1000,
  };
  sessionStorage.setItem(STORAGE_KEY, JSON.stringify(session));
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

export function currentGeneration(): number {
  return generation;
}
