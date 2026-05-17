<script setup lang="ts">
/**
 * 用量计量：meter、事件与聚合。
 *
 * 聚合由服务端 SQL 计算；页面只负责选择条件与展示。
 */
import { ref } from "vue";
import { createMeter, getMeters, getUsageAggregate, getUsageEvents, voidUsageEvent } from "@barezen/api-client";
import type { MeterView, UsageAggregateView, UsageEventView } from "@barezen/shared-types";
import { PlatformApiError } from "@barezen/shared-utils";
import { StateBlock } from "@barezen/ui";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const tenantId = ref("00000000-0000-0000-0000-000000000201");
const customerId = ref("00000000-0000-0000-0000-000000000211");
const meters = ref<MeterView[]>([]);
const meterPage = ref(0);
const meterPageSize = 20;
const meterId = ref("");
const aggregate = ref<UsageAggregateView | null>(null);
const events = ref<UsageEventView[]>([]);
const eventPage = ref(0);
const eventPageSize = 20;
const queryFrom = ref("");
const queryTo = ref("");
const state = ref<"idle" | "loading" | "ready" | "error">("idle");
const errorMessage = ref("");
const meterCode = ref("");
const meterName = ref("");
const meterUnit = ref("requests");

function token(): string | undefined {
  return readSession()?.accessToken;
}

function isoDaysAgo(days: number): string {
  return new Date(Date.now() - days * 24 * 60 * 60 * 1000).toISOString();
}

async function loadMeters(): Promise<void> {
  errorMessage.value = "";
  state.value = "loading";
  try {
    meters.value = await getMeters(
      apiBase,
      tenantId.value.trim(),
      token(),
      meterPage.value,
      meterPageSize,
    );
    if (!meters.value.some((meter) => meter.id === meterId.value)) {
      meterId.value = meters.value.length > 0 ? meters.value[0].id : "";
      aggregate.value = null;
      events.value = [];
      eventPage.value = 0;
    }
    state.value = "ready";
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "计量加载失败";
    state.value = "error";
  }
}

async function searchMeters(): Promise<void> {
  meterPage.value = 0;
  meterId.value = "";
  aggregate.value = null;
  events.value = [];
  eventPage.value = 0;
  await loadMeters();
}

async function changeMeterPage(delta: number): Promise<void> {
  const next = meterPage.value + delta;
  if (next < 0) {
    return;
  }
  meterPage.value = next;
  await loadMeters();
}

async function loadUsage(): Promise<void> {
  if (!meterId.value) {
    errorMessage.value = "请先选择计量";
    return;
  }
  errorMessage.value = "";
  eventPage.value = 0;
  try {
    queryFrom.value = isoDaysAgo(30);
    queryTo.value = new Date().toISOString();
    aggregate.value = await getUsageAggregate(
      apiBase,
      meterId.value,
      customerId.value.trim(),
      queryFrom.value,
      queryTo.value,
      token(),
    );
    await loadEvents();
  } catch (error) {
    aggregate.value = null;
    events.value = [];
    errorMessage.value = error instanceof PlatformApiError ? error.message : "用量查询失败";
  }
}

async function loadEvents(): Promise<void> {
  events.value = await getUsageEvents(
    apiBase,
    meterId.value,
    customerId.value.trim(),
    queryFrom.value,
    queryTo.value,
    token(),
    eventPage.value,
    eventPageSize,
  );
}

async function changeEventPage(delta: number): Promise<void> {
  const next = eventPage.value + delta;
  if (next < 0) {
    return;
  }
  eventPage.value = next;
  errorMessage.value = "";
  try {
    await loadEvents();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "用量查询失败";
  }
}

async function submitMeter(): Promise<void> {
  errorMessage.value = "";
  try {
    await createMeter(
      apiBase,
      {
        tenantId: tenantId.value.trim(),
        code: meterCode.value.trim(),
        name: meterName.value.trim(),
        unit: meterUnit.value.trim(),
      },
      token(),
    );
    meterCode.value = "";
    meterName.value = "";
    meterPage.value = 0;
    await loadMeters();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "创建计量失败";
  }
}

async function voidEvent(event: UsageEventView): Promise<void> {
  const reason = window.prompt("作废原因（可留空）", "重复上报");
  if (reason === null) {
    return;
  }
  errorMessage.value = "";
  try {
    await voidUsageEvent(apiBase, event.id, reason.trim(), token());
    await loadUsage();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "作废失败";
  }
}

function formatTime(value: string): string {
  return new Date(value).toLocaleString("zh-CN");
}
</script>

<template>
  <section>
    <h1 class="page-title">用量</h1>
    <p class="page-note">按计量、客户与时间区间查询事件和聚合。</p>

    <form class="toolbar" @submit.prevent="searchMeters">
      <label>
        <span>租户 ID</span>
        <input v-model="tenantId" required />
      </label>
      <button type="submit">加载计量</button>
    </form>

    <form class="toolbar" @submit.prevent="submitMeter">
      <label>
        <span>计量编码</span>
        <input v-model="meterCode" required pattern="[a-z][a-z0-9-]{1,48}" />
      </label>
      <label>
        <span>名称</span>
        <input v-model="meterName" required maxlength="100" />
      </label>
      <label>
        <span>单位</span>
        <input v-model="meterUnit" required maxlength="30" />
      </label>
      <button type="submit">创建计量</button>
    </form>

    <p v-if="errorMessage" class="form-error" role="alert">{{ errorMessage }}</p>

    <StateBlock v-if="state === 'idle'" kind="empty" title="加载计量后查询用量" />
    <StateBlock v-else-if="state === 'loading'" kind="loading" />
    <StateBlock v-else-if="state === 'error'" kind="error" title="计量加载失败" @retry="loadMeters" />
    <StateBlock v-else-if="meters.length === 0" kind="empty" title="该租户暂无计量" />
    <template v-else>
      <form class="toolbar" @submit.prevent="loadUsage">
        <label>
          <span>计量</span>
          <select v-model="meterId">
            <option v-for="meter in meters" :key="meter.id" :value="meter.id">
              {{ meter.name }}（{{ meter.unit }}）
            </option>
          </select>
        </label>
        <label>
          <span>客户 ID</span>
          <input v-model="customerId" required />
        </label>
        <button type="submit">查询最近 30 天</button>
      </form>

      <div v-if="meters.length > 0 || meterPage > 0" class="pager">
        <button type="button" :disabled="meterPage === 0" @click="changeMeterPage(-1)">
          上一页
        </button>
        <span>计量第 {{ meterPage + 1 }} 页</span>
        <button
          type="button"
          :disabled="meters.length < meterPageSize"
          @click="changeMeterPage(1)"
        >
          下一页
        </button>
      </div>

      <section v-if="aggregate" class="summary">
        <span>总量：{{ aggregate.total }}</span>
        <span>事件数：{{ aggregate.eventCount }}</span>
      </section>

      <table v-if="events.length > 0" class="data-table">
        <thead>
          <tr>
            <th scope="col">数量</th>
            <th scope="col">发生时间</th>
            <th scope="col">接收时间</th>
            <th scope="col">状态</th>
            <th scope="col">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="event in events" :key="event.id">
            <td data-label="数量">{{ event.quantity }}</td>
            <td data-label="发生时间">{{ formatTime(event.occurredAt) }}</td>
            <td data-label="接收时间">{{ formatTime(event.createdAt) }}</td>
            <td data-label="状态">{{ event.voidedAt ? "已作废" : "有效" }}</td>
            <td data-label="操作" class="actions">
              <button
                v-if="!event.voidedAt"
                type="button"
                class="danger"
                @click="voidEvent(event)"
              >
                作废
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-if="events.length > 0 || eventPage > 0" class="pager">
        <button type="button" :disabled="eventPage === 0" @click="changeEventPage(-1)">
          上一页
        </button>
        <span>第 {{ eventPage + 1 }} 页</span>
        <button
          type="button"
          :disabled="events.length < eventPageSize"
          @click="changeEventPage(1)"
        >
          下一页
        </button>
      </div>
      <p v-else-if="aggregate" class="page-note">该区间没有用量事件。</p>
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

.form-error {
  margin: 0 0 var(--bz-space-3);
  color: var(--bz-color-down);
  font-size: var(--bz-text-sm);
}

.summary {
  display: flex;
  gap: var(--bz-space-4);
  margin: 0 0 var(--bz-space-3);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.actions {
  display: flex;
  gap: var(--bz-space-2);
  flex-wrap: wrap;
}

.actions button {
  height: auto;
  padding: var(--bz-space-1) var(--bz-space-2);
  border: none;
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-accent);
  color: #ffffff;
  cursor: pointer;
  font-size: var(--bz-text-sm);
}

.actions button.danger {
  background: var(--bz-color-down);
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
