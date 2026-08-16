<script setup lang="ts">
/**
 * 工作区首页。
 *
 * 展示真实环境配置；登录后加载租户列表与所选租户的开发者应用。
 */
import { onMounted, ref } from "vue";
import {
  getMyTenantApplications,
  getMyTenants,
  getPlatformEnvironment,
  rotateApplicationKey,
} from "@barezen/api-client";
import type {
  ApplicationView,
  PlatformEnvironmentResponse,
  TenantView,
} from "@barezen/shared-types";
import { StateBlock, StatusLabel } from "@barezen/ui";
import { PlatformApiError } from "@barezen/shared-utils";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const hasSession = readSession() !== null;
const envState = ref<"loading" | "ready" | "error">("loading");
const environment = ref<PlatformEnvironmentResponse | null>(null);
const tenantState = ref<"idle" | "loading" | "ready" | "error">("idle");
const tenants = ref<TenantView[]>([]);
const selectedTenantId = ref("");
const applicationState = ref<"idle" | "loading" | "ready" | "error">("idle");
const applications = ref<ApplicationView[]>([]);
const errorMessage = ref("");
const appErrorMessage = ref("");
const rotating = ref(false);
const rotatedKey = ref("");
const rotatedSecret = ref("");

async function loadEnvironment(): Promise<void> {
  envState.value = "loading";
  try {
    environment.value = await getPlatformEnvironment(apiBase);
    envState.value = "ready";
  } catch {
    envState.value = "error";
  }
}

async function loadTenants(): Promise<void> {
  const accessToken = readSession()?.accessToken;
  if (!accessToken) {
    return;
  }
  tenantState.value = "loading";
  errorMessage.value = "";
  try {
    tenants.value = await getMyTenants(apiBase, accessToken);
    selectedTenantId.value = tenants.value[0]?.id ?? "";
    tenantState.value = "ready";
    if (selectedTenantId.value) {
      await loadApplications(selectedTenantId.value);
    }
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "租户加载失败";
    tenantState.value = "error";
  }
}

async function loadApplications(tenantId: string): Promise<void> {
  const accessToken = readSession()?.accessToken;
  if (!accessToken || !tenantId) {
    return;
  }
  applicationState.value = "loading";
  appErrorMessage.value = "";
  try {
    applications.value = await getMyTenantApplications(apiBase, tenantId, accessToken);
    applicationState.value = "ready";
  } catch (error) {
    appErrorMessage.value = error instanceof PlatformApiError ? error.message : "应用加载失败";
    applicationState.value = "error";
  }
}

async function onTenantChange(): Promise<void> {
  rotatedKey.value = "";
  rotatedSecret.value = "";
  await loadApplications(selectedTenantId.value);
}

async function rotate(application: ApplicationView): Promise<void> {
  const accessToken = readSession()?.accessToken;
  if (!accessToken || !selectedTenantId.value) {
    return;
  }
  rotating.value = true;
  appErrorMessage.value = "";
  rotatedKey.value = "";
  rotatedSecret.value = "";
  try {
    const updated = await rotateApplicationKey(
      apiBase, selectedTenantId.value, application.id, accessToken);
    rotatedKey.value = updated.apiKey ?? "";
    rotatedSecret.value = updated.apiSecret ?? "";
    await loadApplications(selectedTenantId.value);
  } catch (error) {
    appErrorMessage.value = error instanceof PlatformApiError ? error.message : "轮换失败";
  } finally {
    rotating.value = false;
  }
}

function formatTime(value: string): string {
  return new Date(value).toLocaleString("zh-CN");
}

onMounted(async () => {
  await loadEnvironment();
  await loadTenants();
});
</script>

<template>
  <section>
    <h1 class="page-title">工作区</h1>

    <StateBlock v-if="envState === 'loading'" kind="loading" />
    <StateBlock
      v-else-if="envState === 'error'"
      kind="error"
      title="环境配置加载失败"
      @retry="loadEnvironment"
    />
    <template v-else>
      <div class="summary-grid">
        <div class="summary-card">
          <span class="summary-card__label">当前环境</span>
          <span class="summary-card__value">{{ environment?.environment }}</span>
        </div>
        <div class="summary-card">
          <span class="summary-card__label">API Base</span>
          <span class="summary-card__value summary-card__value--mono">{{ environment?.apiBase }}</span>
        </div>
        <div class="summary-card">
          <span class="summary-card__label">文档地址</span>
          <span class="summary-card__value summary-card__value--mono">{{ environment?.docsUrl }}</span>
        </div>
      </div>

      <div v-if="!hasSession" class="auth-hint">
        <p class="page-note">登录后可查看租户与开发者应用。</p>
        <RouterLink to="/login" class="auth-link">登录开发者门户</RouterLink>
      </div>
      <template v-else>
        <StateBlock v-if="tenantState === 'loading'" kind="loading" />
        <StateBlock
          v-else-if="tenantState === 'error'"
          kind="error"
          title="租户加载失败"
          :message="errorMessage"
          @retry="loadTenants"
        />
        <StateBlock v-else-if="tenants.length === 0" kind="empty" title="暂无租户" />
        <template v-else>
          <label class="tenant-select">
            <span>租户</span>
            <select v-model="selectedTenantId" @change="onTenantChange">
              <option v-for="tenant in tenants" :key="tenant.id" :value="tenant.id">
                {{ tenant.name }} · {{ tenant.slug }}
              </option>
            </select>
          </label>

          <StateBlock v-if="applicationState === 'loading'" kind="loading" />
          <StateBlock
            v-else-if="applicationState === 'error'"
            kind="error"
            title="应用加载失败"
            :message="appErrorMessage"
            @retry="loadApplications(selectedTenantId)"
          />
          <StateBlock
            v-else-if="applications.length === 0"
            kind="empty"
            title="暂无开发者应用"
          />
          <table v-else class="data-table">
            <thead>
              <tr>
                <th scope="col">应用</th>
                <th scope="col">客户端 ID</th>
                <th scope="col">API Key 前缀</th>
                <th scope="col">状态</th>
                <th scope="col">创建时间</th>
                <th scope="col">操作</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="application in applications" :key="application.id">
                <td data-label="应用">{{ application.name }}</td>
                <td data-label="客户端 ID" class="mono">{{ application.clientId }}</td>
                <td data-label="API Key 前缀" class="mono">{{ application.apiKeyPrefix ?? "—" }}</td>
                <td data-label="状态"><StatusLabel :status="application.status" :labels="{ ACTIVE: '已启用', DISABLED: '已停用' }" /></td>
                <td data-label="创建时间">{{ formatTime(application.createdAt) }}</td>
                <td data-label="操作">
                  <button
                    v-if="application.status === 'ACTIVE'"
                    class="link-button"
                    type="button"
                    :disabled="rotating"
                    @click="rotate(application)"
                  >
                    轮换密钥
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
          <p v-if="rotatedSecret" class="secret-once" role="status">
            新密钥（只显示一次）：
            <span class="mono">Key {{ rotatedKey }}</span>
            <span class="mono">Secret {{ rotatedSecret }}</span>
          </p>
        </template>
      </template>
    </template>
  </section>
</template>

<style scoped>
.page-title {
  margin: 0 0 var(--bz-space-5);
  font-size: var(--bz-text-2xl);
  font-weight: 600;
}

.page-note {
  margin: 0 0 var(--bz-space-4);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.summary-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: var(--bz-space-3);
  margin-bottom: var(--bz-space-5);
}

.summary-card {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: var(--bz-space-4);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg);
}

.summary-card__label {
  font-size: var(--bz-text-xs);
  color: var(--bz-color-text-muted);
}

.summary-card__value {
  font-size: var(--bz-text-lg);
  font-weight: 600;
  color: var(--bz-color-text);
}

.summary-card__value--mono {
  font-family: var(--bz-font-mono);
  font-size: var(--bz-text-sm);
  font-weight: 500;
  word-break: break-all;
}

.auth-hint {
  padding: var(--bz-space-5);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg);
}

.auth-link {
  color: var(--bz-color-accent);
  font-size: var(--bz-text-base);
  text-decoration: none;
}

.auth-link:hover {
  text-decoration: underline;
}

.tenant-select {
  display: flex;
  align-items: center;
  gap: var(--bz-space-2);
  margin-bottom: var(--bz-space-4);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.tenant-select select {
  height: 34px;
  min-width: 260px;
  padding: 0 var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  font-size: var(--bz-text-base);
}

.link-button {
  border: none;
  background: none;
  padding: 0;
  color: var(--bz-color-accent);
  font-size: var(--bz-text-sm);
  cursor: pointer;
}

.link-button:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.secret-once {
  display: flex;
  flex-wrap: wrap;
  gap: var(--bz-space-3);
  margin: var(--bz-space-3) 0 0;
  padding: var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  font-size: var(--bz-text-sm);
  word-break: break-all;
}

.data-table {
  width: 100%;
  border-collapse: collapse;
  background: var(--bz-color-bg);
  border: var(--bz-border-width) solid var(--bz-color-border);
}

.data-table th,
.data-table td {
  padding: var(--bz-space-2) var(--bz-space-3);
  border-bottom: var(--bz-border-width) solid var(--bz-color-border);
  text-align: left;
  font-size: var(--bz-text-sm);
}

.mono {
  font-family: var(--bz-font-mono);
  word-break: break-all;
}

@media (max-width: 720px) {
  .tenant-select {
    align-items: flex-start;
    flex-direction: column;
  }

  .tenant-select select {
    width: 100%;
    min-width: 0;
  }

  .data-table thead {
    display: none;
  }

  .data-table tr {
    display: block;
    border-bottom: var(--bz-border-width) solid var(--bz-color-border);
    padding: var(--bz-space-2) 0;
  }

  .data-table td {
    display: flex;
    justify-content: space-between;
    border: none;
  }

  .data-table td::before {
    content: attr(data-label);
    color: var(--bz-color-text-secondary);
  }
}
</style>
