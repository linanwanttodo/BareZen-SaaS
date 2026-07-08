<script setup lang="ts">
/**
 * 客户管理：按租户查询客户，支持修改名称、外部引用与状态。
 */
import { computed, ref } from "vue";
import { getCustomers, updateCustomer } from "@barezen/api-client";
import type { CustomerView } from "@barezen/shared-types";
import { PlatformApiError } from "@barezen/shared-utils";
import { StateBlock, StatusLabel } from "@barezen/ui";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const tenantId = ref("00000000-0000-0000-0000-000000000201");
const customers = ref<CustomerView[]>([]);
const page = ref(0);
const pageSize = 20;
const totalCount = ref<number | null>(null);
// 下一页按响应头总数判定；服务端未返回总数时回退为「满页」推断
const hasNext = computed(() => {
  if (totalCount.value === null) {
    return customers.value.length >= pageSize;
  }
  return (page.value + 1) * pageSize < totalCount.value;
});
const state = ref<"idle" | "loading" | "ready" | "error">("idle");
const errorMessage = ref("");
const editing = ref<CustomerView | null>(null);
const editName = ref("");
const editExternalRef = ref("");
const editStatus = ref("ACTIVE");
const submitting = ref(false);

function token(): string | undefined {
  return readSession()?.accessToken;
}

async function load(): Promise<void> {
  errorMessage.value = "";
  state.value = "loading";
  try {
    const result = await getCustomers(
      apiBase,
      tenantId.value.trim(),
      token(),
      page.value,
      pageSize,
    );
    customers.value = result.items;
    totalCount.value = result.total;
    state.value = "ready";
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "客户加载失败";
    state.value = "error";
  }
}

async function search(): Promise<void> {
  page.value = 0;
  editing.value = null;
  await load();
}

async function changePage(delta: number): Promise<void> {
  const next = page.value + delta;
  if (next < 0) {
    return;
  }
  page.value = next;
  editing.value = null;
  await load();
}

function startEdit(customer: CustomerView): void {
  editing.value = customer;
  editName.value = customer.name;
  editExternalRef.value = customer.externalRef ?? "";
  editStatus.value = customer.status;
}

function cancelEdit(): void {
  editing.value = null;
}

async function saveEdit(): Promise<void> {
  if (!editing.value) {
    return;
  }
  errorMessage.value = "";
  submitting.value = true;
  try {
    const updated = await updateCustomer(
      apiBase,
      editing.value.id,
      {
        name: editName.value.trim(),
        externalRef: editExternalRef.value.trim() || null,
        status: editStatus.value,
      },
      token(),
    );
    customers.value = customers.value.map((item) =>
      item.id === updated.id ? updated : item,
    );
    editing.value = null;
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "客户更新失败";
  } finally {
    submitting.value = false;
  }
}

function formatTime(value: string): string {
  return new Date(value).toLocaleString("zh-CN");
}
</script>

<template>
  <section>
    <h1 class="page-title">客户</h1>
    <p class="page-note">按租户查询客户，支持修改名称、外部引用与启用状态。</p>

    <form class="toolbar" @submit.prevent="search">
      <label>
        <span>租户 ID</span>
        <input v-model="tenantId" required />
      </label>
      <button type="submit">加载客户</button>
    </form>

    <p v-if="errorMessage" class="form-error" role="alert">{{ errorMessage }}</p>

    <form v-if="editing" class="toolbar" @submit.prevent="saveEdit">
      <label>
        <span>名称</span>
        <input v-model="editName" required maxlength="100" />
      </label>
      <label>
        <span>外部引用</span>
        <input v-model="editExternalRef" maxlength="100" />
      </label>
      <label>
        <span>状态</span>
        <select v-model="editStatus">
          <option value="ACTIVE">生效中</option>
          <option value="DISABLED">已停用</option>
        </select>
      </label>
      <button type="submit" :disabled="submitting">
        {{ submitting ? "保存中" : "保存" }}
      </button>
      <button type="button" class="secondary" @click="cancelEdit">取消</button>
    </form>

    <StateBlock v-if="state === 'idle'" kind="empty" title="输入租户 ID 后加载客户" />
    <StateBlock v-else-if="state === 'loading'" kind="loading" />
    <StateBlock
      v-else-if="state === 'error'"
      kind="error"
      title="客户加载失败"
      :message="errorMessage"
      @retry="load"
    />
    <template v-else>
      <table v-if="customers.length > 0" class="data-table">
        <thead>
          <tr>
            <th scope="col">邮箱</th>
            <th scope="col">名称</th>
            <th scope="col">外部引用</th>
            <th scope="col">状态</th>
            <th scope="col">创建时间</th>
            <th scope="col">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="customer in customers" :key="customer.id">
            <td data-label="邮箱">{{ customer.email }}</td>
            <td data-label="名称">{{ customer.name }}</td>
            <td data-label="外部引用">{{ customer.externalRef ?? "-" }}</td>
            <td data-label="状态"><StatusLabel :status="customer.status" /></td>
            <td data-label="创建时间">{{ formatTime(customer.createdAt) }}</td>
            <td data-label="操作" class="actions">
              <button type="button" @click="startEdit(customer)">编辑</button>
            </td>
          </tr>
        </tbody>
      </table>
      <p v-else class="page-note">该租户暂无客户。</p>
      <div v-if="customers.length > 0 || page > 0" class="pager">
        <button type="button" :disabled="page === 0" @click="changePage(-1)">上一页</button>
        <span>第 {{ page + 1 }} 页</span>
        <button
          type="button"
          :disabled="!hasNext"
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
  font-size: var(--bz-text-sm);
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

.pager {
  display: flex;
  align-items: center;
  gap: var(--bz-space-3);
  margin-top: var(--bz-space-3);
  font-size: var(--bz-text-sm);
}

.actions {
  display: flex;
  gap: var(--bz-space-2);
  flex-wrap: wrap;
}

.actions button {
  height: auto;
  padding: var(--bz-space-1) var(--bz-space-2);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  color: var(--bz-color-text);
  cursor: pointer;
  font-size: var(--bz-text-sm);
}

.actions button:hover {
  background: var(--bz-color-bg-subtle);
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

  .toolbar input,
  .toolbar select {
    min-width: 0;
    width: 100%;
  }
}
</style>
