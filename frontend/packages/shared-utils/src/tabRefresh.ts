/**
 * 跨标签页续期协调与访问令牌提供器。
 *
 * 会话本体保留在各自标签页的 sessionStorage；需要续期时用跨标签页锁串行化，
 * 续期结果通过 localStorage 短暂共享（默认 10 秒后过期）并用 storage 事件通知
 * 其他标签页，避免复制标签页并发使用同一个单次刷新令牌。
 */

export interface SharedRefreshResult<T> {
  fromRefreshToken: string;
  session: T;
  expiresAt: number;
}

interface TabLockManager {
  request<R>(
    name: string,
    options: { mode: "exclusive" },
    callback: () => Promise<R>,
  ): Promise<R>;
}

interface LockRecord {
  owner: string;
  expiresAt: number;
}

function browserStorage(): Storage | null {
  try {
    if (typeof localStorage === "undefined") {
      return null;
    }
    return localStorage;
  } catch {
    return null;
  }
}

function parseJson<T>(raw: string | null): T | null {
  if (!raw) {
    return null;
  }
  try {
    return JSON.parse(raw) as T;
  } catch {
    return null;
  }
}

function createOwnerId(): string {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return crypto.randomUUID();
  }
  return `${Date.now()}-${Math.random().toString(36).slice(2)}`;
}

function delay(millis: number): Promise<void> {
  return new Promise((resolve) => {
    setTimeout(resolve, millis);
  });
}

/**
 * 跨标签页互斥执行。优先使用 Web Locks API；不支持时退回 localStorage 租约锁。
 */
export async function withTabLock<T>(lockName: string, task: () => Promise<T>): Promise<T> {
  const lockManager = typeof navigator !== "undefined"
    ? (navigator as Navigator & { locks?: TabLockManager }).locks
    : undefined;
  if (lockManager && typeof lockManager.request === "function") {
    return lockManager.request(lockName, { mode: "exclusive" }, () => task());
  }
  return withStorageLock(lockName, task);
}

async function withStorageLock<T>(lockName: string, task: () => Promise<T>): Promise<T> {
  const storage = browserStorage();
  if (!storage) {
    return task();
  }
  const key = `${lockName}.lock`;
  const owner = createOwnerId();
  const deadline = Date.now() + 15_000;
  while (true) {
    const now = Date.now();
    const current = parseJson<LockRecord>(safeGet(storage, key));
    if (!current || typeof current.expiresAt !== "number" || current.expiresAt <= now) {
      if (safeSet(storage, key, JSON.stringify({ owner, expiresAt: now + 10_000 }))) {
        const confirmed = parseJson<LockRecord>(safeGet(storage, key));
        if (confirmed?.owner === owner) {
          try {
            return await task();
          } finally {
            const held = parseJson<LockRecord>(safeGet(storage, key));
            if (held?.owner === owner) {
              safeRemove(storage, key);
            }
          }
        }
      }
    }
    if (Date.now() >= deadline) {
      return task();
    }
    await delay(20);
  }
}

function safeGet(storage: Storage, key: string): string | null {
  try {
    return storage.getItem(key);
  } catch {
    return null;
  }
}

function safeSet(storage: Storage, key: string, value: string): boolean {
  try {
    storage.setItem(key, value);
    return true;
  } catch {
    return false;
  }
}

function safeRemove(storage: Storage, key: string): void {
  try {
    storage.removeItem(key);
  } catch {
    // 忽略存储不可用
  }
}

export function readSharedRefreshResult<T>(key: string): SharedRefreshResult<T> | null {
  const storage = browserStorage();
  if (!storage) {
    return null;
  }
  const result = parseJson<SharedRefreshResult<T>>(safeGet(storage, key));
  if (!result || typeof result.fromRefreshToken !== "string"
      || typeof result.expiresAt !== "number" || !result.session) {
    return null;
  }
  if (result.expiresAt <= Date.now()) {
    safeRemove(storage, key);
    return null;
  }
  return result;
}

export function writeSharedRefreshResult<T>(key: string, result: SharedRefreshResult<T>): void {
  const storage = browserStorage();
  if (!storage) {
    return;
  }
  safeSet(storage, key, JSON.stringify(result));
}

export function clearSharedRefreshResult(key: string): void {
  const storage = browserStorage();
  if (storage) {
    safeRemove(storage, key);
  }
}

export function subscribeSharedRefreshResult<T>(
  key: string,
  handler: (result: SharedRefreshResult<T>) => void,
): () => void {
  if (typeof window === "undefined") {
    return () => undefined;
  }
  const listener = (event: StorageEvent) => {
    if (event.key !== key || !event.newValue) {
      return;
    }
    const result = parseJson<SharedRefreshResult<T>>(event.newValue);
    if (!result || typeof result.fromRefreshToken !== "string"
        || typeof result.expiresAt !== "number" || !result.session) {
      return;
    }
    if (result.expiresAt <= Date.now()) {
      return;
    }
    handler(result);
  };
  window.addEventListener("storage", listener);
  return () => window.removeEventListener("storage", listener);
}
