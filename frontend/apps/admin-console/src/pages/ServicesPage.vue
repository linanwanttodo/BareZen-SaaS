<script setup lang="ts">
/**
 * 系统服务与队列状态页。
 *
 * 展示真实服务名、三态状态与检查时间；下方展示业务队列的消息数与死信标记。
 * 不展示 Nacos IP、端口、实例 ID 或数据库信息。
 * 平台管理员权限不足时显示 403 专属文案，其余错误保留后端返回的信息。
 */
import { computed, onMounted, ref } from "vue";
import { getQueueDepth, getServiceStatus } from "@barezen/api-client";
import type { QueueDepthResponse, ServiceStatusResponse } from "@barezen/shared-types";
import { StateBlock, StatusBadge } from "@barezen/ui";
import { readSession } from "@/auth";
import { toApiFailureState } from "./apiFailureState";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const state = ref<"loading" | "ready" | "forbidden" | "error">("loading");
const statuses = ref<ServiceStatusResponse | null>(null);
const queues = ref<QueueDepthResponse | null>(null);
const errorMessage = ref("");

const backlogTotal = computed(() =>
  (queues.value?.queues ?? []).reduce((sum, item) => sum + item.messages, 0),
);
const deadLetterTotal = computed(() =>
  (queues.value?.queues ?? []).filter((item) => item.deadLetter).length,
);

async function load() {
  state.value = "loading";
  errorMessage.value = "";
  try {
    const token = readSession()?.accessToken;
    const [serviceResult, queueResult] = await Promise.all([
      getServiceStatus(apiBase, token),
      getQueueDepth(apiBase, token).catch(() => null),
    ]);
    statuses.value = serviceResult;
    queues.value = queueResult;
    state.value = "ready";
  } catch (error) {
    const failure = toApiFailureState(error);
    errorMessage.value = failure.message;
    state.value = failure.forbidden ? "forbidden" : "error";
  }
}

function formatTime(value: string): string {
  return new Date(value).toLocaleString("zh-CN");
}

onMounted(load);
</script>

<template>
  <section>
    <h1 class="page-title">系统服务</h1>
    <StateBlock v-if="state === 'loading'" kind="loading" />
    <StateBlock
      v-else-if="state === 'forbidden'"
      kind="error"
      title="需要平台管理员权限"
      :message="errorMessage"
      @retry="load"
    />
    <StateBlock
      v-else-if="state === 'error'"
      kind="error"
      title="服务状态加载失败"
      :message="errorMessage"
      @retry="load"
    />
    <StateBlock
      v-else-if="!statuses || statuses.services.length === 0"
      kind="empty"
      title="暂无服务"
    />
    <template v-else>
      <p class="page-note">检查时间：{{ formatTime(statuses.checkedAt) }}</p>
      <table class="services-table">
        <thead>
          <tr>
            <th scope="col">服务名</th>
            <th scope="col">状态</th>
            <th scope="col">检查时间</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="item in statuses.services" :key="item.name">
            <td data-label="服务名">{{ item.name }}</td>
            <td data-label="状态"><StatusBadge :status="item.status" /></td>
            <td data-label="检查时间">{{ formatTime(item.checkedAt) }}</td>
          </tr>
        </tbody>
      </table>

      <h2 class="section-title">消息队列</h2>
      <StateBlock
        v-if="queues && !queues.available"
        kind="empty"
        title="队列监控未配置"
        message="未连接 RabbitMQ 管理接口，部署时设置管理地址与凭据后可用。"
      />
      <StateBlock
        v-else-if="queues && queues.queues.length === 0"
        kind="empty"
        title="暂无队列"
      />
      <template v-else-if="queues">
        <p class="page-note">
          共 {{ queues.queues.length }} 个队列，积压消息 {{ backlogTotal }} 条，
          死信队列 {{ deadLetterTotal }} 个。检查时间：{{ formatTime(queues.checkedAt) }}
        </p>
        <table class="services-table">
          <thead>
            <tr>
              <th scope="col">队列名</th>
              <th scope="col">消息数</th>
              <th scope="col">消费者</th>
              <th scope="col">类型</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="item in queues.queues" :key="item.queue">
              <td data-label="队列名"><code>{{ item.queue }}</code></td>
              <td data-label="消息数">{{ item.messages }}</td>
              <td data-label="消费者">{{ item.consumers }}</td>
              <td data-label="类型">
                <span v-if="item.deadLetter" class="queue-pill queue-pill--dlq">死信</span>
                <span v-else class="queue-pill">业务</span>
              </td>
            </tr>
          </tbody>
        </table>
      </template>
    </template>
  </section>
</template>

<style scoped>.services-table {
  width: 100%;
  border-collapse: collapse;
  background: var(--bz-color-bg);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  overflow: hidden;
  font-size: var(--bz-text-base);
}

.services-table th,
.services-table td {
  padding: var(--bz-space-3) var(--bz-space-4);
  text-align: left;
  border-bottom: var(--bz-border-width) solid var(--bz-color-border);
}

.services-table th {
  font-size: var(--bz-text-sm);
  font-weight: 500;
  color: var(--bz-color-text-muted);
  background: var(--bz-color-bg-subtle);
}

.services-table tbody tr:last-child td {
  border-bottom: none;
}

.services-table code {
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.queue-pill {
  display: inline-block;
  padding: 1px var(--bz-space-2);
  border-radius: var(--bz-radius-pill);
  background: var(--bz-color-bg-chip);
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-xs);
  line-height: 20px;
}

.queue-pill--dlq {
  background: var(--bz-color-warn-soft);
  color: var(--bz-color-warn);
}

@media (max-width: 720px) {
  .services-table thead {
    display: none;
  }

  .services-table,
  .services-table tbody,
  .services-table tr,
  .services-table td {
    display: block;
    width: 100%;
  }

  .services-table tr {
    border-bottom: var(--bz-border-width) solid var(--bz-color-border);
    padding: var(--bz-space-3) 0;
  }

  .services-table td {
    display: flex;
    justify-content: space-between;
    gap: var(--bz-space-4);
    border-bottom: none;
    padding: var(--bz-space-1) var(--bz-space-4);
  }

  .services-table td::before {
    content: attr(data-label);
    color: var(--bz-color-text-muted);
    font-size: var(--bz-text-sm);
  }
}
</style>
