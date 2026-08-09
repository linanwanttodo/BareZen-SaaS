<script setup lang="ts">
/**
 * 权益与配额：功能定义、客户授权、检查与消费。
 */
import { ref } from "vue";
import {
  checkEntitlement,
  consumeEntitlement,
  createFeature,
  getEntitlements,
  getFeatures,
  getTenants,
  grantEntitlement,
} from "@barezen/api-client";
import type {
  EntitlementCheckView,
  EntitlementView,
  FeatureView,
  TenantView,
} from "@barezen/shared-types";
import { PlatformApiError } from "@barezen/shared-utils";
import { StateBlock } from "@barezen/ui";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const tenants = ref<TenantView[]>([]);
const tenantId = ref("");
const customerId = ref("00000000-0000-0000-0000-000000000211");
const featureCode = ref("api_calls");
const consumeAmount = ref(1);
const features = ref<FeatureView[]>([]);
const entitlements = ref<EntitlementView[]>([]);
const entitlementPage = ref(0);
const entitlementPageSize = 20;
const check = ref<EntitlementCheckView | null>(null);
const state = ref<"idle" | "loading" | "ready" | "error">("idle");
const errorMessage = ref("");
const newCode = ref("");
const newName = ref("");
const newType = ref("QUOTA");
const grantFeatureCode = ref("api_calls");
const grantLimit = ref<number | string | null>(1000);
const consumeSubmitting = ref(false);
const grantStart = ref(localDateTime(new Date()));
const grantEnd = ref(localDateTime(new Date(Date.now() + 30 * 24 * 60 * 60 * 1000)));
const grantSubmitting = ref(false);

function token(): string | undefined {
  return readSession()?.accessToken;
}

async function load(): Promise<void> {
  errorMessage.value = "";
  state.value = "loading";
  try {
    if (!tenantId.value) {
      tenants.value = await getTenants(apiBase, token());
      tenantId.value = tenants.value[0]?.id ?? "";
    }
    if (!tenantId.value) {
      features.value = [];
      entitlements.value = [];
      state.value = "ready";
      return;
    }
    const [featureList, entitlementList] = await Promise.all([
      getFeatures(apiBase, tenantId.value, token()),
      getEntitlements(
        apiBase,
        tenantId.value,
        customerId.value.trim(),
        token(),
        entitlementPage.value,
        entitlementPageSize,
      ),
    ]);
    features.value = featureList;
    entitlements.value = entitlementList;
    state.value = "ready";
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "权益加载失败";
    state.value = "error";
  }
}

async function search(): Promise<void> {
  entitlementPage.value = 0;
  await load();
}

async function changePage(delta: number): Promise<void> {
  const next = entitlementPage.value + delta;
  if (next < 0) {
    return;
  }
  entitlementPage.value = next;
  await load();
}

async function submitFeature(): Promise<void> {
  errorMessage.value = "";
  try {
    await createFeature(
      apiBase,
      tenantId.value,
      { code: newCode.value.trim(), name: newName.value.trim(), type: newType.value },
      token(),
    );
    newCode.value = "";
    newName.value = "";
    await load();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "创建功能失败";
  }
}

async function submitGrant(): Promise<void> {
  errorMessage.value = "";
  if (!grantFeatureCode.value.trim()) {
    errorMessage.value = "功能编码不能为空";
    return;
  }
  const rawValue: string | number | null = grantLimit.value;
  const rawLimit = typeof rawValue === "string"
    ? rawValue.trim()
    : rawValue === null || rawValue === undefined ? "" : String(rawValue);
  let limitValue: number | null = null;
  if (rawLimit !== "") {
    const parsed = Number(rawLimit);
    if (!Number.isInteger(parsed) || parsed < 1) {
      errorMessage.value = "额度必须是正整数，留空为不限量";
      return;
    }
    limitValue = parsed;
  }
  grantSubmitting.value = true;
  try {
    await grantEntitlement(
      apiBase,
      {
        tenantId: tenantId.value,
        customerId: customerId.value.trim(),
        featureCode: grantFeatureCode.value.trim(),
        limitValue,
        periodStart: new Date(grantStart.value).toISOString(),
        periodEnd: new Date(grantEnd.value).toISOString(),
      },
      token(),
    );
    await load();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "授权失败";
  } finally {
    grantSubmitting.value = false;
  }
}

async function doCheck(): Promise<void> {
  errorMessage.value = "";
  try {
    check.value = await checkEntitlement(
      apiBase,
      tenantId.value,
      customerId.value.trim(),
      featureCode.value.trim(),
      token(),
    );
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "检查失败";
  }
}

async function doConsume(): Promise<void> {
  if (consumeSubmitting.value) {
    return;
  }
  errorMessage.value = "";
  consumeSubmitting.value = true;
  try {
    check.value = await consumeEntitlement(
      apiBase,
      tenantId.value,
      customerId.value.trim(),
      featureCode.value.trim(),
      consumeAmount.value,
      token(),
    );
    await load();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "消费失败";
  } finally {
    consumeSubmitting.value = false;
  }
}

function formatTime(value: string): string {
  return new Date(value).toLocaleString("zh-CN");
}

function localDateTime(date: Date): string {
  const pad = (value: number): string => String(value).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
    + `T${pad(date.getHours())}:${pad(date.getMinutes())}`;
}
</script>

<template>
  <section>
    <h1 class="page-title">权益</h1>
    <p class="page-note">功能定义与客户配额；消费使用行锁，超限返回冲突。</p>

    <form class="toolbar" @submit.prevent="search">
      <label>
        <span>租户</span>
        <select v-model="tenantId" required @change="search">
          <option value="" disabled>选择租户</option>
          <option v-for="tenant in tenants" :key="tenant.id" :value="tenant.id">
            {{ tenant.name }}（{{ tenant.slug }}）
          </option>
        </select>
      </label>
      <label>
        <span>客户 ID</span>
        <input v-model="customerId" required />
      </label>
      <button type="submit">加载权益</button>
    </form>

    <form class="toolbar" @submit.prevent="submitFeature">
      <label>
        <span>功能编码</span>
        <input v-model="newCode" required pattern="[a-z][a-z0-9_]{1,48}" />
      </label>
      <label>
        <span>名称</span>
        <input v-model="newName" required maxlength="100" />
      </label>
      <label>
        <span>类型</span>
        <select v-model="newType">
          <option value="QUOTA">配额</option>
          <option value="BOOLEAN">开关</option>
        </select>
      </label>
      <button type="submit">创建功能</button>
    </form>

    <h2 class="section-title">手工授权</h2>
    <form class="toolbar" @submit.prevent="submitGrant">
      <label>
        <span>功能编码</span>
        <input v-model="grantFeatureCode" required />
      </label>
      <label>
        <span>额度（留空为不限量）</span>
        <input
          v-model="grantLimit"
          type="text"
          inputmode="numeric"
          placeholder="留空为不限量"
        />
      </label>
      <label>
        <span>周期开始</span>
        <input v-model="grantStart" type="datetime-local" required />
      </label>
      <label>
        <span>周期结束</span>
        <input v-model="grantEnd" type="datetime-local" required />
      </label>
      <button type="submit" :disabled="grantSubmitting">
        {{ grantSubmitting ? "授权中" : "授权" }}
      </button>
    </form>

    <p v-if="errorMessage" class="form-error" role="alert">{{ errorMessage }}</p>

    <StateBlock v-if="state === 'idle'" kind="empty" title="加载后查看权益" />
    <StateBlock v-else-if="state === 'loading'" kind="loading" />
    <StateBlock v-else-if="state === 'error'" kind="error" title="权益加载失败" @retry="load" />
    <template v-else>
      <h2 class="section-title">功能</h2>
      <table v-if="features.length > 0" class="data-table">
        <thead>
          <tr>
            <th scope="col">编码</th>
            <th scope="col">名称</th>
            <th scope="col">类型</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="feature in features" :key="feature.id">
            <td data-label="编码">{{ feature.code }}</td>
            <td data-label="名称">{{ feature.name }}</td>
            <td data-label="类型">{{ feature.type }}</td>
          </tr>
        </tbody>
      </table>
      <p v-else class="page-note">尚未定义功能。</p>

      <h2 class="section-title">客户权益</h2>
      <table v-if="entitlements.length > 0" class="data-table">
        <thead>
          <tr>
            <th scope="col">功能</th>
            <th scope="col">额度</th>
            <th scope="col">已用</th>
            <th scope="col">周期</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="item in entitlements" :key="item.id">
            <td data-label="功能">{{ item.featureCode }}</td>
            <td data-label="额度">{{ item.limitValue ?? "不限" }}</td>
            <td data-label="已用">{{ item.usedValue }}</td>
            <td data-label="周期">
              {{ formatTime(item.periodStart) }} - {{ formatTime(item.periodEnd) }}
            </td>
          </tr>
        </tbody>
      </table>
      <div v-if="entitlements.length > 0 || entitlementPage > 0" class="pager">
        <button type="button" :disabled="entitlementPage === 0" @click="changePage(-1)">
          上一页
        </button>
        <span>第 {{ entitlementPage + 1 }} 页</span>
        <button
          type="button"
          :disabled="entitlements.length < entitlementPageSize"
          @click="changePage(1)"
        >
          下一页
        </button>
      </div>
      <p v-else class="page-note">该客户暂无权益。</p>

      <form class="toolbar" @submit.prevent="doCheck">
        <label>
          <span>功能编码</span>
          <input v-model="featureCode" required />
        </label>
        <label>
          <span>消费数量</span>
          <input v-model.number="consumeAmount" type="number" min="1" />
        </label>
        <button type="submit">检查</button>
        <button type="button" class="secondary" :disabled="consumeSubmitting" @click="doConsume">
          {{ consumeSubmitting ? "消费中" : "消费" }}
        </button>
      </form>

      <p v-if="check" class="check-line">
        允许：{{ check.allowed ? "是" : "否" }}，额度：{{ check.limit ?? "不限" }}，
        已用：{{ check.used }}，剩余：{{ check.remaining ?? "不限" }}
      </p>
    </template>
  </section>
</template>

<style scoped>
.page-title {
  margin: 0 0 var(--bz-space-1);
  font-size: var(--bz-text-xl);
  font-weight: 600;
}

.page-note {
  margin: 0 0 var(--bz-space-3);
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
}

.pager {
  display: flex;
  align-items: center;
  gap: var(--bz-space-3);
  margin-top: var(--bz-space-3);
  font-size: var(--bz-text-sm);
}

.section-title {
  margin: var(--bz-space-4) 0 var(--bz-space-2);
  font-size: var(--bz-text-lg);
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: var(--bz-space-2);
  align-items: flex-end;
  margin-bottom: var(--bz-space-3);
}

.toolbar label {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-1);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.toolbar input,
.toolbar select {
  height: 34px;
  min-width: 180px;
  padding: 0 var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  font-size: var(--bz-text-sm);
}

.toolbar button {
  height: 34px;
  padding: 0 var(--bz-space-3);
  border: none;
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-accent);
  color: #ffffff;
  cursor: pointer;
}

.toolbar button.secondary {
  background: var(--bz-color-bg-subtle);
  color: var(--bz-color-text);
  border: var(--bz-border-width) solid var(--bz-color-border);
}

.form-error {
  margin: 0 0 var(--bz-space-3);
  color: var(--bz-color-down);
  font-size: var(--bz-text-sm);
}

.check-line {
  margin: var(--bz-space-2) 0 0;
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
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

@media (max-width: 720px) {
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
