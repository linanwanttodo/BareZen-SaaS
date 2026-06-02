<script setup lang="ts">
/**
 * 订阅查询与取消。
 *
 * 先按邮箱定位客户，再列出该客户的订阅；支持到期取消、立即取消、恢复与续费。
 */
import { ref } from "vue";
import {
  cancelSubscription,
  getCustomerByEmail,
  getSubscriptions,
  pauseSubscription,
  renewSubscription,
  resumePausedSubscription,
  resumeSubscription,
} from "@barezen/api-client";
import type { CustomerView, SubscriptionView } from "@barezen/shared-types";
import { PlatformApiError } from "@barezen/shared-utils";
import { StateBlock, StatusLabel } from "@barezen/ui";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const email = ref("demo-customer@barezen.local");
const tenantId = ref("00000000-0000-0000-0000-000000000201");
const state = ref<"idle" | "loading" | "ready" | "error">("idle");
const customer = ref<CustomerView | null>(null);
const subscriptions = ref<SubscriptionView[]>([]);
const subscriptionPage = ref(0);
const subscriptionPageSize = 20;
const actionError = ref("");
const renewReference = ref("");
const renewSubmitting = ref(false);

function token(): string | undefined {
  return readSession()?.accessToken;
}

function confirmThen(action: () => Promise<void> | void, message: string): void {
  if (window.confirm(message)) {
    void action();
  }
}

async function search(): Promise<void> {
  actionError.value = "";
  state.value = "loading";
  try {
    customer.value = await getCustomerByEmail(apiBase, email.value.trim(), tenantId.value.trim(), token());
    subscriptionPage.value = 0;
    await loadSubscriptions();
    state.value = "ready";
  } catch (error) {
    customer.value = null;
    subscriptions.value = [];
    actionError.value = error instanceof PlatformApiError ? error.message : "查询失败";
    state.value = "error";
  }
}

async function loadSubscriptions(): Promise<void> {
  if (!customer.value) {
    return;
  }
  subscriptions.value = await getSubscriptions(
    apiBase,
    customer.value.id,
    token(),
    subscriptionPage.value,
    subscriptionPageSize,
  );
}

async function changePage(delta: number): Promise<void> {
  const next = subscriptionPage.value + delta;
  if (next < 0) {
    return;
  }
  subscriptionPage.value = next;
  actionError.value = "";
  try {
    await loadSubscriptions();
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "查询失败";
  }
}

async function cancel(subscription: SubscriptionView, atPeriodEnd: boolean): Promise<void> {
  actionError.value = "";
  try {
    const updated = await cancelSubscription(apiBase, subscription.id, atPeriodEnd, token());
    replace(updated);
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "取消失败";
  }
}

async function renew(subscription: SubscriptionView): Promise<void> {
  actionError.value = "";
  if (!renewReference.value.trim()) {
    actionError.value = "续费需要填写支付凭据";
    return;
  }
  if (renewSubmitting.value) {
    return;
  }
  renewSubmitting.value = true;
  try {
    const updated = await renewSubscription(
      apiBase,
      subscription.id,
      renewReference.value.trim(),
      token(),
    );
    replace(updated);
    renewReference.value = "";
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "续费失败";
  } finally {
    renewSubmitting.value = false;
  }
}

async function resume(subscription: SubscriptionView): Promise<void> {
  actionError.value = "";
  try {
    const updated = await resumeSubscription(apiBase, subscription.id, token());
    replace(updated);
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "恢复失败";
  }
}

async function pause(subscription: SubscriptionView): Promise<void> {
  actionError.value = "";
  try {
    const updated = await pauseSubscription(apiBase, subscription.id, token());
    replace(updated);
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "暂停失败";
  }
}

async function resumePause(subscription: SubscriptionView): Promise<void> {
  actionError.value = "";
  try {
    const updated = await resumePausedSubscription(apiBase, subscription.id, token());
    replace(updated);
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "恢复失败";
  }
}

function replace(updated: SubscriptionView): void {
  subscriptions.value = subscriptions.value.map((item) =>
    item.id === updated.id ? updated : item,
  );
}

function formatTime(value: string): string {
  return new Date(value).toLocaleString("zh-CN");
}
</script>

<template>
  <section>
    <h1 class="page-title">订阅</h1>
    <p class="page-note">按客户邮箱查询订阅，支持到期取消、立即取消、暂停恢复与续费。</p>

    <form class="search-form" @submit.prevent="search">
      <label>
        <span>客户邮箱</span>
        <input v-model="email" type="email" required />
      </label>
      <label>
        <span>租户 ID</span>
        <input v-model="tenantId" required />
      </label>
      <button type="submit">查询</button>
    </form>

    <p v-if="actionError" class="form-error" role="alert">{{ actionError }}</p>

    <StateBlock v-if="state === 'idle'" kind="empty" title="输入客户邮箱后查询" />
    <StateBlock v-else-if="state === 'loading'" kind="loading" />
    <StateBlock v-else-if="state === 'error'" kind="error" title="订阅查询失败" @retry="search" />
    <template v-else-if="customer">
      <p class="customer-line">{{ customer.name }} · {{ customer.email }}</p>
      <label class="renew-field">
        <span>续费支付凭据</span>
        <input v-model="renewReference" placeholder="支付渠道返回的凭据" />
      </label>
      <StateBlock v-if="subscriptions.length === 0" kind="empty" title="该客户暂无订阅" />
      <table v-else class="data-table">
        <thead>
          <tr>
            <th scope="col">状态</th>
            <th scope="col">当前周期</th>
            <th scope="col">到期取消</th>
            <th scope="col">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="item in subscriptions" :key="item.id">
            <td data-label="状态"><StatusLabel :status="item.status" /></td>
            <td data-label="当前周期">
              {{ formatTime(item.currentPeriodStart) }} - {{ formatTime(item.currentPeriodEnd) }}
            </td>
            <td data-label="到期取消">{{ item.cancelAtPeriodEnd ? "是" : "否" }}</td>
            <td data-label="操作" class="actions">
              <template v-if="item.status === 'ACTIVE' && !item.cancelAtPeriodEnd">
                <button type="button" @click="cancel(item, true)">到期取消</button>
                <button
                  type="button"
                  class="danger"
                  @click="confirmThen(() => cancel(item, false), '立即取消该订阅？取消后不再扣费。')"
                >
                  立即取消
                </button>
              </template>
              <button
                v-if="item.status === 'ACTIVE' && item.cancelAtPeriodEnd"
                type="button"
                @click="resume(item)"
              >
                恢复订阅
              </button>
              <button
                v-if="item.status === 'ACTIVE' && !item.cancelAtPeriodEnd"
                type="button"
                @click="pause(item)"
              >
                暂停
              </button>
              <button
                v-if="item.status === 'PAUSED'"
                type="button"
                @click="resumePause(item)"
              >
                恢复运行
              </button>
              <button
                v-if="item.status === 'ACTIVE' || item.status === 'PAST_DUE'"
                type="button"
                :disabled="renewSubmitting"
                @click="renew(item)"
              >
                续费
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-if="subscriptions.length > 0 || subscriptionPage > 0" class="pager">
        <button type="button" :disabled="subscriptionPage === 0" @click="changePage(-1)">
          上一页
        </button>
        <span>第 {{ subscriptionPage + 1 }} 页</span>
        <button
          type="button"
          :disabled="subscriptions.length < subscriptionPageSize"
          @click="changePage(1)"
        >
          下一页
        </button>
      </div>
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
  margin: 0 0 var(--bz-space-4);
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

.search-form {
  display: flex;
  flex-wrap: wrap;
  gap: var(--bz-space-3);
  align-items: flex-end;
  margin-bottom: var(--bz-space-3);
}

.search-form label {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-1);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.search-form input {
  height: 34px;
  min-width: 240px;
  padding: 0 var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  font-size: var(--bz-text-base);
}

.search-form button,
.actions button {
  height: 34px;
  padding: 0 var(--bz-space-3);
  border: none;
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-accent);
  color: #ffffff;
  cursor: pointer;
}

.renew-field {
  display: flex;
  align-items: center;
  gap: var(--bz-space-2);
  margin-bottom: var(--bz-space-3);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.renew-field input {
  height: 32px;
  min-width: 240px;
  padding: 0 var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  font-size: var(--bz-text-base);
}

.actions {
  display: flex;
  gap: var(--bz-space-2);
  flex-wrap: wrap;
}

.actions button {
  height: auto;
  padding: var(--bz-space-1) var(--bz-space-2);
  font-size: var(--bz-text-sm);
}

.actions button.danger {
  background: var(--bz-color-down);
}

.form-error {
  margin: 0 0 var(--bz-space-3);
  color: var(--bz-color-down);
  font-size: var(--bz-text-sm);
}

.customer-line {
  margin: 0 0 var(--bz-space-2);
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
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
  .search-form input,
  .renew-field input {
    min-width: 0;
    width: 100%;
  }

  .renew-field {
    flex-direction: column;
    align-items: stretch;
  }
}

</style>
