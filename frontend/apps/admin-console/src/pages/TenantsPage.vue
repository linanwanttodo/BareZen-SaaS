<script setup lang="ts">
/**
 * 租户列表与创建。
 *
 * 数据来自网关管理端接口，不做本地假数据；创建成功后重新拉取列表。
 */
import { onMounted, ref } from "vue";
import { createTenant, getTenants } from "@barezen/api-client";
import type { TenantView } from "@barezen/shared-types";
import { StateBlock } from "@barezen/ui";
import { PlatformApiError } from "@barezen/shared-utils";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const state = ref<"loading" | "ready" | "error">("loading");
const tenants = ref<TenantView[]>([]);
const name = ref("");
const slug = ref("");
const submitting = ref(false);
const formError = ref("");

function token(): string | undefined {
  return readSession()?.accessToken;
}

async function load(): Promise<void> {
  state.value = "loading";
  try {
    tenants.value = await getTenants(apiBase, token());
    state.value = "ready";
  } catch {
    state.value = "error";
  }
}

async function submit(): Promise<void> {
  if (submitting.value) {
    return;
  }
  formError.value = "";
  submitting.value = true;
  try {
    await createTenant(apiBase, { name: name.value.trim(), slug: slug.value.trim() }, token());
    name.value = "";
    slug.value = "";
    await load();
  } catch (error) {
    formError.value = error instanceof PlatformApiError
      ? error.message
      : "创建失败，请稍后重试";
  } finally {
    submitting.value = false;
  }
}

function formatTime(value: string): string {
  return new Date(value).toLocaleString("zh-CN");
}

onMounted(load);
</script>

<template>
  <section>
    <header class="page-header">
      <h1 class="page-title">租户</h1>
      <p class="page-note">租户拥有独立成员与开发者应用，数据保存在 tenant_db。</p>
    </header>

    <form class="tenant-form" @submit.prevent="submit">
      <label class="tenant-form__field">
        <span>名称</span>
        <input v-model="name" name="name" required maxlength="100" placeholder="Acme Corp" />
      </label>
      <label class="tenant-form__field">
        <span>标识</span>
        <input
          v-model="slug"
          name="slug"
          required
          pattern="[a-z0-9](?:[a-z0-9-]{1,38}[a-z0-9])"
          placeholder="acme-corp"
        />
      </label>
      <button class="tenant-form__submit" type="submit" :disabled="submitting">
        {{ submitting ? "创建中" : "创建租户" }}
      </button>
    </form>
    <p v-if="formError" class="form-error" role="alert">{{ formError }}</p>

    <StateBlock v-if="state === 'loading'" kind="loading" />
    <StateBlock v-else-if="state === 'error'" kind="error" title="租户加载失败" @retry="load" />
    <StateBlock v-else-if="tenants.length === 0" kind="empty" title="暂无租户" />
    <table v-else class="data-table">
      <thead>
        <tr>
          <th scope="col">名称</th>
          <th scope="col">标识</th>
          <th scope="col">状态</th>
          <th scope="col">创建时间</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="tenant in tenants" :key="tenant.id">
          <td data-label="名称">{{ tenant.name }}</td>
          <td data-label="标识">{{ tenant.slug }}</td>
          <td data-label="状态">{{ tenant.status }}</td>
          <td data-label="创建时间">{{ formatTime(tenant.createdAt) }}</td>
        </tr>
      </tbody>
    </table>
  </section>
</template>

<style scoped>
.page-title {
  margin: 0 0 var(--bz-space-1);
  font-size: var(--bz-text-xl);
}

.page-note {
  margin: 0;
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
}

.page-header {
  margin-bottom: var(--bz-space-4);
}

.tenant-form {
  display: flex;
  flex-wrap: wrap;
  gap: var(--bz-space-3);
  align-items: flex-end;
  padding: var(--bz-space-4);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  margin-bottom: var(--bz-space-3);
}

.tenant-form__field {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-1);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.tenant-form__field input {
  height: 36px;
  width: 200px;
  padding: 0 var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  font-size: var(--bz-text-base);
  color: var(--bz-color-text);
  background: var(--bz-color-bg);
}

.tenant-form__submit {
  height: 36px;
  padding: 0 var(--bz-space-4);
  border: none;
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-accent);
  color: #ffffff;
  cursor: pointer;
}

.tenant-form__submit:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.form-error {
  margin: 0 0 var(--bz-space-3);
  color: var(--bz-color-down);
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
  .tenant-form__field input {
    width: 100%;
    box-sizing: border-box;
  }

  .tenant-form__field {
    flex: 1 1 100%;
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
