<script setup lang="ts">
/**
 * 账单列表与生命周期操作。
 *
 * 金额以分保存，页面按元输入；finalize 生成正式编号。
 */
import { onMounted, ref } from "vue";
import {
  addInvoiceLine,
  createInvoice,
  finalizeInvoice,
  getCustomers,
  getInvoices,
  getTenants,
  markInvoicePaid,
  voidInvoice,
} from "@barezen/api-client";
import type { CustomerView, InvoiceView, TenantView } from "@barezen/shared-types";
import { PlatformApiError, formatMinorAmount } from "@barezen/shared-utils";
import { StateBlock, StatusLabel } from "@barezen/ui";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const customerId = ref("");
const tenantId = ref("");
const tenants = ref<TenantView[]>([]);
const customers = ref<CustomerView[]>([]);
const state = ref<"idle" | "loading" | "ready" | "error">("idle");
const invoices = ref<InvoiceView[]>([]);
const invoicePage = ref(0);
const invoicePageSize = 20;
const selected = ref<InvoiceView | null>(null);
const lineDescription = ref("订阅费用");
const lineQuantity = ref(1);
const lineUnitYuan = ref("99.00");
const lineSubmitting = ref(false);
const actionError = ref("");

function token(): string | undefined {
  return readSession()?.accessToken;
}

async function reloadCustomers(): Promise<void> {
  customerId.value = "";
  customers.value = [];
  if (tenantId.value) {
    try {
      const page = await getCustomers(apiBase, tenantId.value, token(), 0, 50);
      customers.value = page.items;
      customerId.value = customers.value[0]?.id ?? "";
    } catch {
      customers.value = [];
    }
  }
  await load();
}

onMounted(async () => {
  try {
    tenants.value = await getTenants(apiBase, token(), 0, 50);
    tenantId.value = tenants.value[0]?.id ?? "";
  } catch {
    tenants.value = [];
  }
  await reloadCustomers();
});

function confirmThen(action: () => Promise<void> | void, message: string): void {
  if (window.confirm(message)) {
    void action();
  }
}

function isoNow(): string {
  return new Date().toISOString();
}

function isoInDays(days: number): string {
  return new Date(Date.now() + days * 24 * 60 * 60 * 1000).toISOString();
}

async function load(): Promise<void> {
  actionError.value = "";
  state.value = "loading";
  try {
    invoices.value = await getInvoices(
      apiBase,
      customerId.value.trim(),
      token(),
      invoicePage.value,
      invoicePageSize,
    );
    state.value = "ready";
    if (selected.value) {
      selected.value = invoices.value.find((item) => item.id === selected.value?.id) ?? null;
    }
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "账单加载失败";
    state.value = "error";
  }
}

async function search(): Promise<void> {
  invoicePage.value = 0;
  await load();
}

async function changePage(delta: number): Promise<void> {
  const next = invoicePage.value + delta;
  if (next < 0) {
    return;
  }
  invoicePage.value = next;
  await load();
}

async function createDraft(): Promise<void> {
  actionError.value = "";
  try {
    const invoice = await createInvoice(
      apiBase,
      {
        tenantId: tenantId.value.trim(),
        customerId: customerId.value.trim(),
        currency: "CNY",
        periodStart: isoNow(),
        periodEnd: isoInDays(30),
        dueAt: isoInDays(7),
      },
      token(),
    );
    selected.value = invoice;
    invoicePage.value = 0;
    await load();
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "创建账单失败";
  }
}

async function addLine(): Promise<void> {
  if (!selected.value || lineSubmitting.value) {
    return;
  }
  actionError.value = "";
  const yuan = Number(lineUnitYuan.value);
  if (!Number.isFinite(yuan) || yuan <= 0) {
    actionError.value = "单价必须大于 0";
    return;
  }
  lineSubmitting.value = true;
  const invoiceId = selected.value.id;
  try {
    selected.value = await addInvoiceLine(
      apiBase,
      invoiceId,
      {
        description: lineDescription.value.trim(),
        quantity: lineQuantity.value,
        unitAmount: Math.round(yuan * 100),
      },
      token(),
    );
    await load();
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "添加明细失败";
  } finally {
    lineSubmitting.value = false;
  }
}

async function finalize(): Promise<void> {
  if (!selected.value) {
    return;
  }
  await run(() => finalizeInvoice(apiBase, selected.value!.id, token()));
}

async function pay(): Promise<void> {
  if (!selected.value) {
    return;
  }
  const amount = selected.value.total - selected.value.amountPaid;
  if (amount <= 0) {
    actionError.value = "该账单没有待付金额";
    return;
  }
  await run(() => markInvoicePaid(apiBase, selected.value!.id, amount, token()));
}

async function voidCurrent(): Promise<void> {
  if (!selected.value) {
    return;
  }
  await run(() => voidInvoice(apiBase, selected.value!.id, token()));
}

async function run(action: () => Promise<InvoiceView>): Promise<void> {
  actionError.value = "";
  try {
    selected.value = await action();
    await load();
  } catch (error) {
    actionError.value = error instanceof PlatformApiError ? error.message : "操作失败";
  }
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
    <h1 class="page-title">账单</h1>
    <p class="page-note">草稿可添加明细，开具后生成正式编号并进入待支付。</p>

    <form class="toolbar" @submit.prevent="search">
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
      <button type="submit">查询</button>
      <button type="button" class="secondary" @click="createDraft">新建草稿</button>
    </form>

    <p v-if="actionError" class="form-error" role="alert">{{ actionError }}</p>

    <StateBlock v-if="state === 'idle'" kind="empty" title="输入客户 ID 后查询账单" />
    <StateBlock v-else-if="state === 'loading'" kind="loading" />
    <StateBlock v-else-if="state === 'error'" kind="error" title="账单加载失败" @retry="load" />
    <StateBlock v-else-if="invoices.length === 0" kind="empty" title="该客户暂无账单" />
    <table v-else class="data-table">
      <thead>
        <tr>
          <th scope="col">编号</th>
          <th scope="col">状态</th>
          <th scope="col">总额</th>
          <th scope="col">已付</th>
          <th scope="col">操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="invoice in invoices" :key="invoice.id">
          <td data-label="编号">{{ invoice.number }}</td>
          <td data-label="状态"><StatusLabel :status="invoice.status" /></td>
          <td data-label="总额">{{ formatAmount(invoice.total, invoice.currency) }}</td>
          <td data-label="已付">{{ formatAmount(invoice.amountPaid, invoice.currency) }}</td>
          <td data-label="操作">
            <button class="link-button" type="button" @click="selected = invoice">查看</button>
          </td>
        </tr>
      </tbody>
    </table>
    <div v-if="invoices.length > 0 || invoicePage > 0" class="pager">
      <button type="button" :disabled="invoicePage === 0" @click="changePage(-1)">
        上一页
      </button>
      <span>第 {{ invoicePage + 1 }} 页</span>
      <button
        type="button"
        :disabled="invoices.length < invoicePageSize"
        @click="changePage(1)"
      >
        下一页
      </button>
    </div>

    <section v-if="selected" class="detail">
      <h2 class="detail__title">{{ selected.number }}（<StatusLabel :status="selected.status" />）</h2>
      <p class="detail__meta">
        {{ formatTime(selected.periodStart) }} - {{ formatTime(selected.periodEnd) }}，
        到期 {{ formatTime(selected.dueAt) }}
      </p>

      <ul v-if="selected.lines.length > 0" class="lines">
        <li v-for="line in selected.lines" :key="line.id">
          {{ line.description }} × {{ line.quantity }} = {{ formatAmount(line.amount, selected.currency) }}
        </li>
      </ul>
      <p v-else class="detail__meta">暂无明细</p>

      <form v-if="selected.status === 'DRAFT'" class="line-form" @submit.prevent="addLine">
        <input v-model="lineDescription" required maxlength="200" placeholder="明细说明" />
        <input v-model.number="lineQuantity" type="number" min="1" max="1000" required />
        <input v-model="lineUnitYuan" type="number" min="0.01" step="0.01" required />
        <button type="submit" :disabled="lineSubmitting">
          {{ lineSubmitting ? "添加中" : "添加明细" }}
        </button>
      </form>

      <div class="actions">
        <button v-if="selected.status === 'DRAFT'" type="button" @click="finalize">开具账单</button>
        <button
          v-if="selected.status === 'OPEN' && selected.total > selected.amountPaid"
          type="button"
          @click="pay"
        >
          记录付款
        </button>
        <button
          v-if="selected.status === 'DRAFT' || selected.status === 'OPEN'"
          type="button"
          class="danger"
          @click="confirmThen(voidCurrent, '作废该账单？作废后不可恢复。')"
        >
          作废
        </button>
      </div>
    </section>
  </section>
</template>

<style scoped>.toolbar,
.line-form {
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
.line-form input {
  height: 34px;
  padding: 0 var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  font-size: var(--bz-text-sm);
}

.toolbar input {
  min-width: 280px;
}

.toolbar button,
.line-form button,
.actions button {
  height: 34px;
  padding: 0 var(--bz-space-3);
  border: none;
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-ink);
  color: #ffffff;
  cursor: pointer;
}

.toolbar button.secondary {
  background: var(--bz-color-bg-subtle);
  color: var(--bz-color-text);
  border: var(--bz-border-width) solid var(--bz-color-border);
}

.actions button.danger {
  background: var(--bz-color-down);
}

.detail {
  margin-top: var(--bz-space-4);
  padding: var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
}

.detail__title {
  margin: 0 0 var(--bz-space-1);
  font-size: var(--bz-text-lg);
}

.detail__meta {
  margin: 0 0 var(--bz-space-2);
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
}

.lines {
  margin: 0 0 var(--bz-space-3);
  padding-left: var(--bz-space-4);
  font-size: var(--bz-text-sm);
}

.actions {
  display: flex;
  gap: var(--bz-space-2);
  flex-wrap: wrap;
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
  .toolbar input {
    min-width: 0;
    width: 100%;
  }
}

</style>
