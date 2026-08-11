<script setup lang="ts">
/**
 * 开发者门户资源页：客户、订阅与用量。
 *
 * 数据全部来自真实接口，按当前租户加载；没有数据时显示空状态。
 */
import { computed, onMounted, ref } from "vue";
import {
  getCustomers,
  getMeters,
  getPlatformEnvironment,
  getSubscriptions,
  getUsageAggregate,
} from "@barezen/api-client";
import type {
  CustomerView,
  MeterView,
  SubscriptionView,
  TenantView,
} from "@barezen/shared-types";
import { StateBlock, StatusLabel } from "@barezen/ui";
import { PlatformApiError, formatMinorAmount } from "@barezen/shared-utils";
import { readSession } from "@/auth";
import { getMyTenants } from "@barezen/api-client";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const tenants = ref<TenantView[]>([]);
const tenantId = ref("");
const customerState = ref<"loading" | "ready" | "error">("loading");
const customers = ref<CustomerView[]>([]);
const selectedCustomerId = ref("");
const subscriptionState = ref<"idle" | "loading" | "ready" | "error">("idle");
const subscriptions = ref<SubscriptionView[]>([]);
const meterState = ref<"idle" | "loading" | "ready" | "error">("idle");
const meters = ref<MeterView[]>([]);
const aggregate = ref<{ total: number; eventCount: number } | null>(null);
const errorMessage = ref("");

const selectedCustomer = computed(() =>
  customers.value.find((item) => item.id === selectedCustomerId.value) ?? null);

function token(): string | undefined {
  return readSession()?.accessToken;
}

async function load(): Promise<void> {
  customerState.value = "loading";
  errorMessage.value = "";
  try {
    if (tenants.value.length === 0) {
      tenants.value = await getMyTenants(apiBase, token());
      tenantId.value = tenants.value[0]?.id ?? "";
    }
    if (!tenantId.value) {
      customers.value = [];
      customerState.value = "ready";
      return;
    }
    const page = await getCustomers(apiBase, tenantId.value, token());
    customers.value = page.items;
    selectedCustomerId.value = customers.value[0]?.id ?? "";
    customerState.value = "ready";
    await loadMeters();
    if (selectedCustomerId.value) {
      await loadSubscriptions();
    }
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "资源加载失败";
    customerState.value = "error";
  }
}

async function loadMeters(): Promise<void> {
  meterState.value = "loading";
  try {
    meters.value = await getMeters(apiBase, tenantId.value, token());
    meterState.value = "ready";
    await loadAggregate();
  } catch {
    meterState.value = "error";
  }
}

async function loadAggregate(): Promise<void> {
  if (!meters.value[0] || !selectedCustomerId.value) {
    aggregate.value = null;
    return;
  }
  const now = new Date();
  const from = new Date(now.getTime() - 30 * 24 * 60 * 60 * 1000);
  try {
    aggregate.value = await getUsageAggregate(
      apiBase, meters.value[0].id, selectedCustomerId.value,
      from.toISOString(), now.toISOString(), token());
  } catch {
    aggregate.value = null;
  }
}

async function loadSubscriptions(): Promise<void> {
  if (!selectedCustomerId.value) {
    subscriptionState.value = "idle";
    subscriptions.value = [];
    return;
  }
  subscriptionState.value = "loading";
  try {
    subscriptions.value = await getSubscriptions(
      apiBase, selectedCustomerId.value, token());
    subscriptionState.value = "ready";
  } catch {
    subscriptionState.value = "error";
  }
}

async function onCustomerChange(): Promise<void> {
  await loadSubscriptions();
  await loadAggregate();
}

function formatTime(value: string): string {
  return new Date(value).toLocaleString("zh-CN");
}

onMounted(load);
</script>

<template>
  <section>
    <h1 class="page-title">客户与订阅</h1>
    <p class="page-note">按当前租户展示客户、订阅与最近 30 天用量；数据来自真实接口。</p>

    <StateBlock v-if="customerState === 'loading'" kind="loading" />
    <StateBlock
      v-else-if="customerState === 'error'"
      kind="error"
      title="资源加载失败"
      :message="errorMessage"
      @retry="load"
    />
    <template v-else>
      <label class="tenant-select">
        <span>租户</span>
        <select v-model="tenantId" @change="load">
          <option v-for="tenant in tenants" :key="tenant.id" :value="tenant.id">
            {{ tenant.name }} · {{ tenant.slug }}
          </option>
        </select>
      </label>

      <StateBlock v-if="customers.length === 0" kind="empty" title="暂无客户" />
      <template v-else>
        <label class="tenant-select">
          <span>客户</span>
          <select v-model="selectedCustomerId" @change="onCustomerChange">
            <option v-for="customer in customers" :key="customer.id" :value="customer.id">
              {{ customer.name }} · {{ customer.email }}
            </option>
          </select>
        </label>

        <h2 class="section-title">订阅</h2>
        <StateBlock v-if="subscriptionState === 'loading'" kind="loading" />
        <StateBlock
          v-else-if="subscriptionState === 'error'"
          kind="error"
          title="订阅加载失败"
          @retry="loadSubscriptions"
        />
        <StateBlock v-else-if="subscriptions.length === 0" kind="empty" title="暂无订阅" />
        <table v-else class="data-table">
          <thead>
            <tr>
              <th scope="col">订阅</th>
              <th scope="col">状态</th>
              <th scope="col">当前周期</th>
              <th scope="col">周期末取消</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="subscription in subscriptions" :key="subscription.id">
              <td data-label="订阅" class="mono">{{ subscription.id }}</td>
              <td data-label="状态"><StatusLabel :status="subscription.status" /></td>
              <td data-label="当前周期">
                {{ formatTime(subscription.currentPeriodStart) }} —
                {{ formatTime(subscription.currentPeriodEnd) }}
              </td>
              <td data-label="周期末取消">{{ subscription.cancelAtPeriodEnd ? "是" : "否" }}</td>
            </tr>
          </tbody>
        </table>

        <h2 class="section-title">最近 30 天用量</h2>
        <StateBlock v-if="meterState === 'loading'" kind="loading" />
        <StateBlock
          v-else-if="meterState === 'error'"
          kind="error"
          title="用量加载失败"
          @retry="loadMeters"
        />
        <StateBlock v-else-if="meters.length === 0" kind="empty" title="暂无计量项" />
        <div v-else class="usage-summary">
          <div class="usage-item">
            <span class="usage-item__label">计量项</span>
            <span class="usage-item__value">{{ meters[0].name }}（{{ meters[0].unit }}）</span>
          </div>
          <div class="usage-item">
            <span class="usage-item__label">合计用量</span>
            <span class="usage-item__value">{{ aggregate ? aggregate.total : "—" }}</span>
          </div>
          <div class="usage-item">
            <span class="usage-item__label">事件数</span>
            <span class="usage-item__value">{{ aggregate ? aggregate.eventCount : "—" }}</span>
          </div>
          <div v-if="selectedCustomer" class="usage-item">
            <span class="usage-item__label">客户</span>
            <span class="usage-item__value">{{ selectedCustomer.email }}</span>
          </div>
        </div>
        <p v-if="aggregate && aggregate.total === 0" class="page-note">
          该客户最近 30 天没有用量记录。
        </p>
      </template>
    </template>
  </section>
</template>

<style scoped>
.page-title {
  margin: 0 0 var(--bz-space-2);
  font-size: var(--bz-text-2xl);
  font-weight: 600;
}

.page-note {
  margin: 0 0 var(--bz-space-4);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.section-title {
  margin: var(--bz-space-5) 0 var(--bz-space-3);
  font-size: var(--bz-text-lg);
  font-weight: 600;
}

.tenant-select {
  display: flex;
  align-items: center;
  gap: var(--bz-space-2);
  margin-bottom: var(--bz-space-3);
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

.usage-summary {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: var(--bz-space-3);
}

.usage-item {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-1);
  padding: var(--bz-space-4);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg);
}

.usage-item__label {
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-muted);
}

.usage-item__value {
  font-size: var(--bz-text-lg);
  font-weight: 500;
  word-break: break-all;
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
