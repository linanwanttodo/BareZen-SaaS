import type { LoginResponse } from "@barezen/shared-types";

const STORAGE_KEY = "barezen.developer.session";
let generation = 0;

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
