<script setup lang="ts">
/**
 * 支付意图与退款。
 *
 * 使用 manual 渠道完成本地确认与退款；金额按分保存，页面以元输入。
 */
import { onMounted, ref } from "vue";
import {
  confirmPaymentIntent,
  createPaymentIntent,
  createRefund,
  getCustomers,
  getPaymentIntents,
  getTenants,
} from "@barezen/api-client";
import type { PaymentIntentView } from "@barezen/shared-types";
import type { CustomerView, TenantView } from "@barezen/shared-types";
import { PlatformApiError, formatMinorAmount, minorUnitFactor } from "@barezen/shared-utils";
import { StateBlock, StatusLabel } from "@barezen/ui";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const customerId = ref("");
const tenantId = ref("");
const tenants = ref<TenantView[]>([]);
const customers = ref<CustomerView[]>([]);
const state = ref<"idle" | "loading" | "ready" | "error">("idle");
const intents = ref<PaymentIntentView[]>([]);
const paymentPage = ref(0);
const paymentPageSize = 20;
const amountYuan = ref("99.00");
const description = ref("本地演示支付");
const refundAmountYuan = ref("");
const pendingIntentKey = ref<{ fingerprint: string; key: string } | null>(null);
const pendingRefundKey = ref<{ fingerprint: string; key: string } | null>(null);
const actionError = ref("");
const submitting = ref(false);

function token(): string | undefined {
  return readSession()?.accessToken;
}

async function reloadCustomers(): Promise<void> {
  customerId.value = "";
  customers.value = [];
  if (!tenantId.value) {
    return;
  }
  try {
    const page = await getCustomers(apiBase, tenantId.value, token(), 0, 50);
    customers.value = page.items;
    customerId.value = customers.value[0]?.id ?? "";
  } catch {
    customers.value = [];
  }
  await load();
}

onMounted(async () => {
  await loadScopes();
  await load();
});

async function loadScopes(): Promise<void> {
  try {
    tenants.value = await getTenants(apiBase, token(), 0, 50);
    tenantId.value = tenants.value[0]?.id ?? "";
    if (tenantId.value) {
      const page = await getCustomers(apiBase, tenantId.value, token(), 0, 50);
      customers.value = page.items;
      customerId.value = customers.value[0]?.id ?? "";
    }
  } catch {
    tenants.value = [];
    customers.value = [];
  }
}

function confirmThen(action: () => Promise<void> | void, message: string): void {
  if (window.confirm(message)) {
    void action();
  }
}

function newKey(prefix: string): string {
  return `${prefix}-${crypto.randomUUID()}`;
}

const refundSubmitting = ref(false);
const intentIdempotencyKey = ref("");

async function load(): Promise<void> {
  actionError.value = "";
  state.value = "loading";
  try {
    intents.value = await getPaymentIntents(
      apiBase,
      customerId.value.trim(),
      token(),
      paymentPage.value,
      paymentPageSize,
    );
    state.value = "ready";
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "支付列表加载失败";
    state.value = "error";
  }
}

async function search(): Promise<void> {
  paymentPage.value = 0;
  await load();
}

async function changePage(delta: number): Promise<void> {
  const next = paymentPage.value + delta;
  if (next < 0) {
    return;
  }
  paymentPage.value = next;
  await load();
}

async function submitIntent(): Promise<void> {
  actionError.value = "";
  const yuan = Number(amountYuan.value);
  if (!Number.isFinite(yuan) || yuan <= 0) {
    actionError.value = "金额必须大于 0";
    return;
  }
  // 每次新提交生成新幂等键；仅在同一表单内容的重试中复用，成功后清空
  const amount = Math.round(yuan * 100);
  const fingerprint = `${tenantId.value.trim()}|${customerId.value.trim()}|${amount}|${description.value.trim()}`;
  const intentKey = pendingIntentKey.value?.fingerprint === fingerprint
    ? pendingIntentKey.value.key
    : crypto.randomUUID();
  pendingIntentKey.value = { fingerprint, key: intentKey };
  intentIdempotencyKey.value = intentKey;
  submitting.value = true;
  try {
    await createPaymentIntent(
      apiBase,
      {
        tenantId: tenantId.value.trim(),
        customerId: customerId.value.trim(),
        amount,
        currency: "CNY",
        description: description.value.trim() || undefined,
        idempotencyKey: intentIdempotencyKey.value,
      },
      token(),
    );
    pendingIntentKey.value = null;
    paymentPage.value = 0;
    await load();
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "创建支付失败";
  } finally {
    submitting.value = false;
  }
}

async function confirm(intent: PaymentIntentView): Promise<void> {
  actionError.value = "";
  try {
    const updated = await confirmPaymentIntent(
      apiBase,
      intent.id,
      newKey("manual"),
      token(),
    );
    replace(updated);
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "确认支付失败";
  }
}

function refundAmountOf(intent: PaymentIntentView): number {
  const raw = refundAmountYuan.value.trim();
  if (!raw) {
    return remainingOf(intent);
  }
  const yuan = Number(raw);
  if (!Number.isFinite(yuan) || yuan <= 0) {
    throw new Error("退款金额必须大于 0");
  }
  const amount = Math.round(yuan * minorUnitFactor(intent.currency));
  if (amount > remainingOf(intent)) {
    throw new Error("退款金额不能超过剩余可退金额");
  }
  return amount;
}

async function refund(intent: PaymentIntentView): Promise<void> {
  if (refundSubmitting.value) {
    return;
  }
  actionError.value = "";
  let amount: number;
  try {
    amount = refundAmountOf(intent);
  } catch (error) {
    actionError.value = error instanceof Error ? error.message : "退款金额不合法";
    return;
  }
  // 同一笔退款的重试复用幂等键；成功后清空，同额下一次退款生成新键
  const fingerprint = `${intent.id}|${amount}`;
  const idempotencyKey = pendingRefundKey.value?.fingerprint === fingerprint
    ? pendingRefundKey.value.key
    : crypto.randomUUID();
  pendingRefundKey.value = { fingerprint, key: idempotencyKey };
  refundSubmitting.value = true;
  try {
    await createRefund(
      apiBase,
      intent.id,
      {
        amount,
        reason: "本地演示退款",
        idempotencyKey,
      },
      token(),
    );
    pendingRefundKey.value = null;
    refundAmountYuan.value = "";
    await load();
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "退款失败";
  } finally {
    refundSubmitting.value = false;
  }
}

function refundedOf(intent: PaymentIntentView): number {
  return intent.refundedAmount ?? 0;
}

function remainingOf(intent: PaymentIntentView): number {
  return intent.amount - refundedOf(intent);
}

function replace(updated: PaymentIntentView): void {
  intents.value = intents.value.map((item) => (item.id === updated.id ? updated : item));
}

function formatAmount(amount: number, currency: string): string {
  return formatMinorAmount(amount, currency);
}

function formatTime(value: string): string {
  return new Date(value).toLocaleString("zh-CN");
}
</script>

<template>
  <section>
    <h1 class="page-title">支付</h1>
    <p class="page-note">本地 manual 渠道：确认与退款都会成功，生产需替换为真实渠道。</p>

    <form class="payment-form" @submit.prevent="search">
      <label>
        <span>租户</span>
        <select v-model="tenantId" @change="reloadCustomers">
          <option v-for="item in tenants" :key="item.id" :value="item.id">{{ item.name }}</option>
        </select>
      </label>
      <label>
        <span>客户</span>
        <select v-model="customerId">
          <option v-for="item in customers" :key="item.id" :value="item.id">
            {{ item.name }}（{{ item.email }}）
          </option>
        </select>
      </label>
      <button type="submit">查询支付</button>
    </form>

    <form class="payment-form" @submit.prevent="submitIntent">
      <label>
        <span>金额（元）</span>
        <input v-model="amountYuan" type="number" min="0.01" step="0.01" required />
      </label>
      <label>
        <span>说明</span>
        <input v-model="description" maxlength="200" />
      </label>
      <button type="submit" :disabled="submitting">创建支付</button>
    </form>

    <div class="payment-form">
      <label>
        <span>退款金额（元，留空退剩余）</span>
        <input v-model="refundAmountYuan" type="number" min="0" step="0.01" />
      </label>
    </div>

    <p v-if="actionError" class="form-error" role="alert">{{ actionError }}</p>

    <StateBlock v-if="state === 'idle'" kind="empty" title="输入客户 ID 后查询支付" />
    <StateBlock v-else-if="state === 'loading'" kind="loading" />
    <StateBlock v-else-if="state === 'error'" kind="error" title="支付加载失败" @retry="load" />
    <StateBlock v-else-if="intents.length === 0" kind="empty" title="该客户暂无支付记录" />
    <table v-else class="data-table">
      <thead>
        <tr>
          <th scope="col">金额</th>
          <th scope="col">已退</th>
          <th scope="col">状态</th>
          <th scope="col">渠道</th>
          <th scope="col">创建时间</th>
          <th scope="col">操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="intent in intents" :key="intent.id">
          <td data-label="金额">{{ formatAmount(intent.amount, intent.currency) }}</td>
          <td data-label="已退">
            {{ refundedOf(intent) > 0 ? formatAmount(refundedOf(intent), intent.currency) : "-" }}
          </td>
          <td data-label="状态"><StatusLabel :status="intent.status" /></td>
          <td data-label="渠道">{{ intent.provider }}</td>
          <td data-label="创建时间">{{ formatTime(intent.createdAt) }}</td>
          <td data-label="操作" class="actions">
            <button
              v-if="intent.status === 'REQUIRES_CONFIRMATION'"
              type="button"
              @click="confirm(intent)"
            >
              确认支付
            </button>
            <button
              v-else-if="(intent.status === 'SUCCEEDED' || intent.status === 'PARTIALLY_REFUNDED')
                && remainingOf(intent) > 0"
              type="button"
              class="danger"
              @click="confirmThen(() => refund(intent), '确认退款？留空退剩余金额，填写则按部分退款。该操作立即执行。')"
            >
              退款
            </button>
          </td>
        </tr>
      </tbody>
    </table>
    <div v-if="intents.length > 0 || paymentPage > 0" class="pager">
      <button type="button" :disabled="paymentPage === 0" @click="changePage(-1)">
        上一页
      </button>
      <span>第 {{ paymentPage + 1 }} 页</span>
      <button
        type="button"
        :disabled="intents.length < paymentPageSize"
        @click="changePage(1)"
      >
        下一页
      </button>
    </div>
  </section>
</template>

<style scoped>.payment-form {
  display: flex;
  flex-wrap: wrap;
  gap: var(--bz-space-3);
  align-items: flex-end;
  margin-bottom: var(--bz-space-3);
}

.payment-form label {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-1);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.payment-form input {
  height: 34px;
  min-width: 220px;
  padding: 0 var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  font-size: var(--bz-text-base);
}

.payment-form button,
.actions button {
  height: 34px;
  padding: 0 var(--bz-space-3);
  border: none;
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-ink);
  color: #ffffff;
  cursor: pointer;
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
  .payment-form input {
    min-width: 0;
    width: 100%;
  }
}

</style>
