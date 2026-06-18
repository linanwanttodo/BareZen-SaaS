<script setup lang="ts">
/**
 * 系统服务状态页。
 *
 * 展示真实服务名、三态状态与检查时间；窄屏转为卡片列表。
 * 不展示 Nacos IP、端口、实例 ID 或数据库信息。
 * 平台管理员权限不足时显示 403 专属文案，其余错误保留后端返回的信息。
 */
import { onMounted, ref } from "vue";
import { getServiceStatus } from "@barezen/api-client";
import type { ServiceStatusResponse } from "@barezen/shared-types";
import { StateBlock, StatusBadge } from "@barezen/ui";
import { readSession } from "@/auth";
import { toApiFailureState } from "./apiFailureState";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const state = ref<"loading" | "ready" | "forbidden" | "error">("loading");
const statuses = ref<ServiceStatusResponse | null>(null);
const errorMessage = ref("");

async function load() {
  state.value = "loading";
  errorMessage.value = "";
  try {
    statuses.value = await getServiceStatus(apiBase, readSession()?.accessToken);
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
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.services-table {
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
