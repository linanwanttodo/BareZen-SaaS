<script setup lang="ts">
/**
 * Webhook 端点与投递记录。
 *
 * 投递签名由服务端生成；页面只展示状态与重试结果。
 */
import { ref } from "vue";
import {
  createWebhookEndpoint,
  disableWebhookEndpoint,
  getWebhookDeliveries,
  getWebhookEndpoints,
  retryWebhookDelivery,
  rotateWebhookSecret,
} from "@barezen/api-client";
import type { WebhookDeliveryView, WebhookEndpointView } from "@barezen/shared-types";
import { PlatformApiError } from "@barezen/shared-utils";
import { StateBlock, StatusLabel } from "@barezen/ui";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const tenantId = ref("00000000-0000-0000-0000-000000000201");
const endpoints = ref<WebhookEndpointView[]>([]);
const deliveries = ref<WebhookDeliveryView[]>([]);
const selected = ref<WebhookEndpointView | null>(null);
const deliveryPage = ref(0);
const deliveryPageSize = 20;
const state = ref<"idle" | "loading" | "ready" | "error">("idle");
const errorMessage = ref("");
const url = ref("https://example.com/webhooks/barezen");
const secret = ref("");
const events = ref("payment.intent.succeeded");
const rotatedSecret = ref("");

function token(): string | undefined {
  return readSession()?.accessToken;
}

function confirmThen(action: () => Promise<void> | void, message: string): void {
  if (window.confirm(message)) {
    void action();
  }
}

async function loadEndpoints(): Promise<void> {
  errorMessage.value = "";
  rotatedSecret.value = "";
  state.value = "loading";
  selected.value = null;
  deliveries.value = [];
  deliveryPage.value = 0;
  try {
    endpoints.value = await getWebhookEndpoints(apiBase, tenantId.value.trim(), token());
    state.value = "ready";
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "端点加载失败";
    state.value = "error";
  }
}

async function rotateSecret(endpoint: WebhookEndpointView): Promise<void> {
  errorMessage.value = "";
  try {
    const result = await rotateWebhookSecret(apiBase, endpoint.id, token());
    rotatedSecret.value = result.secret;
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "密钥轮换失败";
  }
}

async function submitEndpoint(): Promise<void> {
  errorMessage.value = "";
  const eventList = events.value.split(",").map((item) => item.trim()).filter(Boolean);
  if (eventList.length === 0) {
    errorMessage.value = "至少填写一个事件";
    return;
  }
  try {
    await createWebhookEndpoint(
      apiBase,
      {
        tenantId: tenantId.value.trim(),
        url: url.value.trim(),
        secret: secret.value,
        events: eventList,
      },
      token(),
    );
    secret.value = "";
    await loadEndpoints();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "创建端点失败";
  }
}

async function selectEndpoint(endpoint: WebhookEndpointView): Promise<void> {
  selected.value = endpoint;
  deliveryPage.value = 0;
  deliveries.value = [];
  await loadDeliveries();
}

async function loadDeliveries(): Promise<void> {
  if (!selected.value) {
    return;
  }
  errorMessage.value = "";
  try {
    deliveries.value = await getWebhookDeliveries(
      apiBase,
      selected.value.id,
      token(),
      deliveryPage.value,
      deliveryPageSize,
    );
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "投递记录加载失败";
  }
}

async function changeDeliveryPage(delta: number): Promise<void> {
  const next = deliveryPage.value + delta;
  if (next < 0) {
    return;
  }
  deliveryPage.value = next;
  await loadDeliveries();
}

async function disable(endpoint: WebhookEndpointView): Promise<void> {
  errorMessage.value = "";
  try {
    await disableWebhookEndpoint(apiBase, endpoint.id, token());
    await loadEndpoints();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "停用失败";
  }
}

async function retry(delivery: WebhookDeliveryView): Promise<void> {
  errorMessage.value = "";
  try {
    const updated = await retryWebhookDelivery(apiBase, delivery.id, token());
    deliveries.value = deliveries.value.map((item) =>
      item.id === updated.id ? updated : item,
    );
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "重试失败";
  }
}

function formatTime(value: string | null): string {
  return value ? new Date(value).toLocaleString("zh-CN") : "-";
}
</script>

<template>
  <section>
    <h1 class="page-title">Webhook</h1>
    <p class="page-note">端点按租户隔离；投递失败最多重试 5 次，退避 1/2/4/8/16 秒。</p>

    <form class="toolbar" @submit.prevent="loadEndpoints">
      <label>
        <span>租户 ID</span>
        <input v-model="tenantId" required />
      </label>
      <button type="submit">加载端点</button>
    </form>

    <form class="toolbar" @submit.prevent="submitEndpoint">
      <label>
        <span>回调地址</span>
        <input v-model="url" required maxlength="500" />
      </label>
      <label>
        <span>签名密钥</span>
        <input v-model="secret" required minlength="16" maxlength="100" type="password" />
      </label>
      <label>
        <span>事件（逗号分隔）</span>
        <input v-model="events" required />
      </label>
      <button type="submit">创建端点</button>
    </form>

    <p v-if="errorMessage" class="form-error" role="alert">{{ errorMessage }}</p>
    <p v-if="rotatedSecret" class="api-key-once" role="status">
      新签名密钥（只显示一次）：<code>{{ rotatedSecret }}</code>
    </p>

    <StateBlock v-if="state === 'idle'" kind="empty" title="加载后查看端点" />
    <StateBlock v-else-if="state === 'loading'" kind="loading" />
    <StateBlock v-else-if="state === 'error'" kind="error" title="端点加载失败" @retry="loadEndpoints" />
    <StateBlock v-else-if="endpoints.length === 0" kind="empty" title="该租户暂无端点" />
    <table v-else class="data-table">
      <thead>
        <tr>
          <th scope="col">地址</th>
          <th scope="col">事件</th>
          <th scope="col">状态</th>
          <th scope="col">操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="endpoint in endpoints" :key="endpoint.id">
          <td data-label="地址">{{ endpoint.url }}</td>
          <td data-label="事件">{{ endpoint.events.join(", ") }}</td>
          <td data-label="状态"><StatusLabel :status="endpoint.status" /></td>
          <td data-label="操作" class="actions">
            <button type="button" @click="selectEndpoint(endpoint)">投递记录</button>
            <button
              type="button"
              @click="confirmThen(() => rotateSecret(endpoint), '轮换签名密钥？旧密钥立即失效，需同步更新接收方配置。')"
            >
              轮换密钥
            </button>
            <button
              v-if="endpoint.status === 'ACTIVE'"
              type="button"
              class="danger"
              @click="confirmThen(() => disable(endpoint), '停用该端点？停用后不再投递事件。')"
            >
              停用
            </button>
          </td>
        </tr>
      </tbody>
    </table>

    <section v-if="selected" class="detail">
      <h2 class="detail__title">{{ selected.url }} 的投递</h2>
      <p v-if="deliveries.length === 0" class="page-note">暂无投递记录。</p>
      <table v-else class="data-table">
        <thead>
          <tr>
            <th scope="col">事件</th>
            <th scope="col">状态</th>
            <th scope="col">次数</th>
            <th scope="col">下次重试</th>
            <th scope="col">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="delivery in deliveries" :key="delivery.id">
            <td data-label="事件">{{ delivery.eventType }}</td>
            <td data-label="状态"><StatusLabel :status="delivery.status" /></td>
            <td data-label="次数">{{ delivery.attempts }}</td>
            <td data-label="下次重试">{{ formatTime(delivery.nextAttemptAt) }}</td>
            <td data-label="操作">
              <button
                v-if="delivery.status !== 'SUCCEEDED'"
                class="link-button"
                type="button"
                @click="retry(delivery)"
              >
                重试
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-if="deliveries.length > 0 || deliveryPage > 0" class="pager">
        <button type="button" :disabled="deliveryPage === 0" @click="changeDeliveryPage(-1)">
          上一页
        </button>
        <span>第 {{ deliveryPage + 1 }} 页</span>
        <button
          type="button"
          :disabled="deliveries.length < deliveryPageSize"
          @click="changeDeliveryPage(1)"
        >
          下一页
        </button>
      </div>
    </section>
  </section>
</template>

<style scoped>
.page-title {
  margin: 0 0 var(--bz-space-1);
  font-size: var(--bz-text-xl);
  font-weight: 600;
}

.pager {
  display: flex;
  align-items: center;
  gap: var(--bz-space-3);
  margin-top: var(--bz-space-3);
  font-size: var(--bz-text-sm);
}

.page-note {
  margin: 0 0 var(--bz-space-3);
  color: var(--bz-color-text-secondary);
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

.toolbar input {
  height: 34px;
  min-width: 200px;
  padding: 0 var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  font-size: var(--bz-text-sm);
}

.toolbar button,
.actions button {
  height: 34px;
  padding: 0 var(--bz-space-3);
  border: none;
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-accent);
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

.link-button {
  background: none;
  border: none;
  color: var(--bz-color-accent);
  cursor: pointer;
  font-size: var(--bz-text-sm);
  padding: 0;
}

.api-key-once {
  margin: 0 0 var(--bz-space-3);
  padding: var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  font-size: var(--bz-text-sm);
  word-break: break-all;
}

.api-key-once code {
  font-family: var(--bz-font-mono);
}

.form-error {
  margin: 0 0 var(--bz-space-3);
  color: var(--bz-color-down);
  font-size: var(--bz-text-sm);
}

.detail {
  margin-top: var(--bz-space-4);
}

.detail__title {
  font-size: var(--bz-text-lg);
  margin: 0 0 var(--bz-space-2);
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
