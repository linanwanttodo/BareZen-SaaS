<script setup lang="ts">
/**
 * 用户管理：用户列表、创建、角色分配与登录记录。
 */
import { onMounted, ref } from "vue";
import {
  assignUserRoles,
  createUser,
  getRoles,
  getUserLoginRecords,
  getUsers,
} from "@barezen/api-client";
import type { LoginRecordView, RoleView, UserView } from "@barezen/shared-types";
import { PlatformApiError } from "@barezen/shared-utils";
import { StateBlock, StatusLabel } from "@barezen/ui";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const state = ref<"loading" | "ready" | "error">("loading");
const users = ref<UserView[]>([]);
const roles = ref<RoleView[]>([]);
const page = ref(0);
const pageSize = 20;
const total = ref<number | null>(null);
const errorMessage = ref("");

const newEmail = ref("");
const newPassword = ref("");
const newDisplayName = ref("");
const submitting = ref(false);

const selectedUser = ref<UserView | null>(null);
const selectedRoles = ref<string[]>([]);
const roleSubmitting = ref(false);
const loginRecords = ref<LoginRecordView[]>([]);
const loginState = ref<"idle" | "loading" | "ready" | "error">("idle");

function token(): string | undefined {
  return readSession()?.accessToken;
}

async function load(): Promise<void> {
  state.value = "loading";
  errorMessage.value = "";
  try {
    const [userPage, roleList] = await Promise.all([
      getUsers(apiBase, token(), page.value, pageSize),
      roles.value.length > 0 ? Promise.resolve(roles.value) : getRoles(apiBase, token()),
    ]);
    users.value = userPage.items;
    total.value = userPage.total;
    roles.value = roleList;
    state.value = "ready";
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "用户加载失败";
    state.value = "error";
  }
}

async function changePage(delta: number): Promise<void> {
  const next = page.value + delta;
  if (next < 0) {
    return;
  }
  page.value = next;
  await load();
}

async function submitUser(): Promise<void> {
  if (submitting.value) {
    return;
  }
  submitting.value = true;
  errorMessage.value = "";
  try {
    await createUser(apiBase, {
      email: newEmail.value.trim(),
      password: newPassword.value,
      displayName: newDisplayName.value.trim(),
    }, token());
    newEmail.value = "";
    newPassword.value = "";
    newDisplayName.value = "";
    page.value = 0;
    await load();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "创建用户失败";
  } finally {
    submitting.value = false;
  }
}

function openUser(user: UserView): void {
  selectedUser.value = user;
  selectedRoles.value = [...user.roles];
  loginRecords.value = [];
  loginState.value = "idle";
}

async function saveRoles(): Promise<void> {
  if (!selectedUser.value || roleSubmitting.value) {
    return;
  }
  roleSubmitting.value = true;
  errorMessage.value = "";
  try {
    const updated = await assignUserRoles(
      apiBase, selectedUser.value.id, selectedRoles.value, token());
    selectedUser.value = updated;
    await load();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "角色保存失败";
  } finally {
    roleSubmitting.value = false;
  }
}

async function loadLoginRecords(): Promise<void> {
  if (!selectedUser.value) {
    return;
  }
  loginState.value = "loading";
  try {
    loginRecords.value = await getUserLoginRecords(
      apiBase, selectedUser.value.id, token());
    loginState.value = "ready";
  } catch {
    loginState.value = "error";
  }
}

function toggleRole(code: string): void {
  const index = selectedRoles.value.indexOf(code);
  if (index >= 0) {
    selectedRoles.value.splice(index, 1);
  } else {
    selectedRoles.value.push(code);
  }
}

function formatTime(value: string): string {
  return new Date(value).toLocaleString("zh-CN");
}

onMounted(load);
</script>

<template>
  <section>
    <h1 class="page-title">用户管理</h1>
    <p class="page-note">平台用户、角色分配与登录记录；用户由管理员创建。</p>

    <form class="tenant-form" @submit.prevent="submitUser">
      <label class="tenant-form__field">
        <span>邮箱</span>
        <input v-model="newEmail" type="email" required />
      </label>
      <label class="tenant-form__field">
        <span>显示名称</span>
        <input v-model="newDisplayName" required maxlength="100" />
      </label>
      <label class="tenant-form__field">
        <span>密码</span>
        <input v-model="newPassword" type="password" required minlength="8" maxlength="72" />
      </label>
      <button class="tenant-form__submit" type="submit" :disabled="submitting">
        {{ submitting ? "创建中" : "创建用户" }}
      </button>
    </form>
    <p v-if="errorMessage" class="form-error" role="alert">{{ errorMessage }}</p>

    <StateBlock v-if="state === 'loading'" kind="loading" />
    <StateBlock
      v-else-if="state === 'error'"
      kind="error"
      title="用户加载失败"
      :message="errorMessage"
      @retry="load"
    />
    <StateBlock v-else-if="users.length === 0" kind="empty" title="暂无用户" />
    <template v-else>
      <table class="data-table">
        <thead>
          <tr>
            <th scope="col">邮箱</th>
            <th scope="col">名称</th>
            <th scope="col">状态</th>
            <th scope="col">角色</th>
            <th scope="col">创建时间</th>
            <th scope="col">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="user in users" :key="user.id">
            <td data-label="邮箱">{{ user.email }}</td>
            <td data-label="名称">{{ user.displayName }}</td>
            <td data-label="状态">
              <StatusLabel :status="user.status" :labels="{ ACTIVE: '已启用', DISABLED: '已停用', PENDING_VERIFICATION: '待验证' }" />
            </td>
            <td data-label="角色">{{ user.roles.join("、") || "—" }}</td>
            <td data-label="创建时间">{{ formatTime(user.createdAt) }}</td>
            <td data-label="操作">
              <button class="link-button" type="button" @click="openUser(user)">角色与登录记录</button>
            </td>
          </tr>
        </tbody>
      </table>
      <div class="pager">
        <button type="button" :disabled="page === 0" @click="changePage(-1)">上一页</button>
        <span>第 {{ page + 1 }} 页{{ total === null ? "" : ` · 共 ${total} 人` }}</span>
        <button type="button" :disabled="users.length < pageSize" @click="changePage(1)">下一页</button>
      </div>
    </template>

    <section v-if="selectedUser" class="detail-panel">
      <header class="detail-panel__header">
        <h2 class="detail-panel__title">角色 · {{ selectedUser.email }}</h2>
        <button class="link-button" type="button" @click="selectedUser = null">关闭</button>
      </header>
      <div class="role-list">
        <label v-for="role in roles" :key="role.code" class="role-item">
          <input
            type="checkbox"
            :checked="selectedRoles.includes(role.code)"
            @change="toggleRole(role.code)"
          />
          <span>{{ role.name }}（{{ role.code }}）</span>
        </label>
      </div>
      <p v-if="roles.length === 0" class="page-note">暂无可用角色。</p>
      <button class="tenant-form__submit" type="button" :disabled="roleSubmitting" @click="saveRoles">
        {{ roleSubmitting ? "保存中" : "保存角色" }}
      </button>

      <h3 class="detail-panel__title">登录记录</h3>
      <button class="link-button" type="button" @click="loadLoginRecords">加载最近登录记录</button>
      <StateBlock v-if="loginState === 'loading'" kind="loading" />
      <StateBlock v-else-if="loginState === 'error'" kind="error" title="登录记录加载失败" @retry="loadLoginRecords" />
      <StateBlock v-else-if="loginState === 'ready' && loginRecords.length === 0" kind="empty" title="暂无登录记录" />
      <table v-else-if="loginState === 'ready'" class="data-table">
        <thead>
          <tr>
            <th scope="col">结果</th>
            <th scope="col">原因</th>
            <th scope="col">来源地址</th>
            <th scope="col">时间</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="record in loginRecords" :key="record.id">
            <td data-label="结果">{{ record.success ? "成功" : "失败" }}</td>
            <td data-label="原因">{{ record.failureReason ?? "—" }}</td>
            <td data-label="来源地址">{{ record.ipAddress ?? "—" }}</td>
            <td data-label="时间">{{ formatTime(record.createdAt) }}</td>
          </tr>
        </tbody>
      </table>
    </section>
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

.pager {
  display: flex;
  align-items: center;
  gap: var(--bz-space-3);
  margin-top: var(--bz-space-3);
  font-size: var(--bz-text-sm);
}

.pager button {
  height: 34px;
  padding: 0 var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  cursor: pointer;
}

.pager button:disabled {
  opacity: 0.6;
  cursor: not-allowed;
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

.link-button {
  border: none;
  background: none;
  padding: 0;
  color: var(--bz-color-accent);
  font-size: var(--bz-text-sm);
  cursor: pointer;
}

.detail-panel {
  margin-top: var(--bz-space-5);
}

.detail-panel__header {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: var(--bz-space-3);
}

.detail-panel__title {
  margin: var(--bz-space-4) 0 var(--bz-space-3);
  font-size: var(--bz-text-lg);
}

.role-list {
  display: flex;
  flex-wrap: wrap;
  gap: var(--bz-space-3);
  margin-bottom: var(--bz-space-3);
}

.role-item {
  display: flex;
  align-items: center;
  gap: var(--bz-space-1);
  font-size: var(--bz-text-sm);
}

@media (max-width: 720px) {
  .tenant-form__field input {
    width: 100%;
  }

  .tenant-form__field {
    flex: 1 1 100%;
  }
}
</style>
