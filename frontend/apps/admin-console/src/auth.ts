import type { LoginResponse } from "@barezen/shared-types";

const STORAGE_KEY = "barezen.admin.session";

export interface AdminSession {
  accessToken: string;
  refreshToken: string;
  displayName: string;
  roles: string[];
  expiresAt: number;
  refreshExpiresAt: number;
}

/**
 * 会话只存在当前标签页，关闭浏览器即失效。
 * 不把令牌写入 localStorage，避免长期驻留。
 */
export function saveSession(login: LoginResponse): AdminSession {
  const session: AdminSession = {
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

export function readSession(): AdminSession | null {
  const raw = sessionStorage.getItem(STORAGE_KEY);
  if (!raw) {
    return null;
  }
  try {
    const session = JSON.parse(raw) as AdminSession;
    // 刷新令牌仍有效时保留会话，由外壳在访问令牌过期后自动续期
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
  sessionStorage.removeItem(STORAGE_KEY);
}