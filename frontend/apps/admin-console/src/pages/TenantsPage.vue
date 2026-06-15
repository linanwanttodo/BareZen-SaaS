<script setup lang="ts">
/**
 * 租户列表与创建。
 *
 * 数据来自网关管理端接口，不做本地假数据；创建成功后重新拉取列表。
 */
import { onMounted, ref } from "vue";
import {
  addTenantMember,
  changeTenantMemberRole,
  createTenant,
  createTenantApplication,
  disableApplication,
  getApplicationAudit,
  getTenantApplications,
  getTenantMembers,
  getTenants,
  removeTenantMember,
  rotateApplicationKey,
} from "@barezen/api-client";
import type {
  ApplicationAuditView,
  ApplicationView,
  MemberView,
  TenantView,
} from "@barezen/shared-types";
import { StateBlock, StatusLabel } from "@barezen/ui";
import { PlatformApiError } from "@barezen/shared-utils";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const state = ref<"loading" | "ready" | "error">("loading");
const tenants = ref<TenantView[]>([]);
const tenantPage = ref(0);
const tenantPageSize = 20;
const name = ref("");
const slug = ref("");
const submitting = ref(false);
const formError = ref("");
const selectedTenant = ref<TenantView | null>(null);
const applications = ref<ApplicationView[]>([]);
const appPage = ref(0);
const appPageSize = 20;
const appState = ref<"idle" | "loading" | "ready" | "error">("idle");
const appName = ref("");
const appSubmitting = ref(false);
const appError = ref("");
const createdApiKey = ref("");
const auditApplication = ref<ApplicationView | null>(null);
const audits = ref<ApplicationAuditView[]>([]);
const members = ref<MemberView[]>([]);
const memberUserId = ref("");
const memberRole = ref("MEMBER");
const memberState = ref<"idle" | "loading" | "ready" | "error">("idle");
const memberError = ref("");
const memberSubmitting = ref(false);

function token(): string | undefined {
  return readSession()?.accessToken;
}

function confirmThen(action: () => Promise<void> | void, message: string): void {
  if (window.confirm(message)) {
    void action();
  }
}

async function load(): Promise<void> {
  state.value = "loading";
  try {
    tenants.value = await getTenants(
      apiBase,
      token(),
      tenantPage.value,
      tenantPageSize,
    );
    state.value = "ready";
  } catch {
    state.value = "error";
  }
}

async function changeTenantPage(delta: number): Promise<void> {
  const next = tenantPage.value + delta;
  if (next < 0) {
    return;
  }
  tenantPage.value = next;
  await load();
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
    tenantPage.value = 0;
    await load();
  } catch (error) {
    formError.value = error instanceof PlatformApiError
      ? error.message
      : "创建失败，请稍后重试";
  } finally {
    submitting.value = false;
  }
}

async function openApplications(tenant: TenantView): Promise<void> {
  if (selectedTenant.value?.id !== tenant.id) {
    appPage.value = 0;
    createdApiKey.value = "";
    auditApplication.value = null;
    audits.value = [];
  }
  appError.value = "";
  selectedTenant.value = tenant;
  await Promise.all([loadApplications(tenant.id), loadMembers(tenant.id)]);
}

let appsSeq = 0;
let membersSeq = 0;

async function loadApplications(tenantId = selectedTenant.value?.id): Promise<void> {
  if (!tenantId) {
    return;
  }
  const seq = ++appsSeq;
  appState.value = "loading";
  appError.value = "";
  try {
    const result = await getTenantApplications(
      apiBase,
      tenantId,
      token(),
      appPage.value,
      appPageSize,
    );
    if (seq !== appsSeq) {
      return;
    }
    applications.value = result;
    appState.value = "ready";
  } catch (error) {
    if (seq !== appsSeq) {
      return;
    }
    appError.value = error instanceof PlatformApiError ? error.message : "应用加载失败";
    appState.value = "error";
  }
}

async function loadMembers(tenantId = selectedTenant.value?.id): Promise<void> {
  if (!tenantId) {
    return;
  }
  const seq = ++membersSeq;
  memberState.value = "loading";
  memberError.value = "";
  try {
    const result = await getTenantMembers(apiBase, tenantId, token());
    if (seq !== membersSeq) {
      return;
    }
    members.value = result;
    memberState.value = "ready";
  } catch (error) {
    if (seq !== membersSeq) {
      return;
    }
    memberError.value = error instanceof PlatformApiError ? error.message : "成员加载失败";
    memberState.value = "error";
  }
}

async function submitMember(): Promise<void> {
  if (!selectedTenant.value) {
    return;
  }
  memberError.value = "";
  if (!memberUserId.value.trim()) {
    memberError.value = "用户 ID 不能为空";
    return;
  }
  memberSubmitting.value = true;
  try {
    await addTenantMember(
      apiBase,
      selectedTenant.value.id,
      { userId: memberUserId.value.trim(), role: memberRole.value },
      token(),
    );
    memberUserId.value = "";
    await loadMembers();
  } catch (error) {
    memberError.value = error instanceof PlatformApiError ? error.message : "添加成员失败";
  } finally {
    memberSubmitting.value = false;
  }
}

function onMemberRoleChanged(member: MemberView, event: Event): void {
  const role = (event.target as HTMLSelectElement).value;
  if (role !== member.role) {
    void changeMemberRole(member, role);
  }
}

async function changeMemberRole(member: MemberView, role: string): Promise<void> {
  if (!selectedTenant.value) {
    return;
  }
  memberError.value = "";
  try {
    await changeTenantMemberRole(apiBase, selectedTenant.value.id, member.id, role, token());
    await loadMembers();
  } catch (error) {
    memberError.value = error instanceof PlatformApiError ? error.message : "修改角色失败";
  }
}

function removeMember(member: MemberView): void {
  if (!selectedTenant.value) {
    return;
  }
  confirmThen(() => deleteTenantMember(member), "移除该成员？移除后无法访问该租户。");
}

async function deleteTenantMember(member: MemberView): Promise<void> {
  if (!selectedTenant.value) {
    return;
  }
  memberError.value = "";
  try {
    await removeTenantMember(apiBase, selectedTenant.value.id, member.id, token());
    await loadMembers();
  } catch (error) {
    memberError.value = error instanceof PlatformApiError ? error.message : "移除成员失败";
  }
}

async function changeAppPage(delta: number): Promise<void> {
  const next = appPage.value + delta;
  if (next < 0) {
    return;
  }
  appPage.value = next;
  await loadApplications();
}

async function submitApplication(): Promise<void> {
  const tenant = selectedTenant.value;
  if (!tenant || appSubmitting.value) {
    return;
  }
  appError.value = "";
  appSubmitting.value = true;
  try {
    const created = await createTenantApplication(
      apiBase,
      tenant.id,
      { name: appName.value.trim() },
      token(),
    );
    createdApiKey.value = created.apiKey ?? "";
    appName.value = "";
    appPage.value = 0;
    await loadApplications();
  } catch (error) {
    appError.value = error instanceof PlatformApiError
      ? error.message
      : "创建应用失败，请稍后重试";
  } finally {
    appSubmitting.value = false;
  }
}

async function rotate(application: ApplicationView): Promise<void> {
  if (!selectedTenant.value) {
    return;
  }
  try {
    const updated = await rotateApplicationKey(
      apiBase,
      selectedTenant.value.id,
      application.id,
      token(),
    );
    createdApiKey.value = updated.apiKey ?? "";
    await loadApplications();
  } catch (error) {
    appError.value = error instanceof PlatformApiError ? error.message : "轮换失败";
  }
}

async function disable(application: ApplicationView): Promise<void> {
  if (!selectedTenant.value) {
    return;
  }
  try {
    await disableApplication(apiBase, selectedTenant.value.id, application.id, token());
    await loadApplications();
  } catch (error) {
    appError.value = error instanceof PlatformApiError ? error.message : "停用失败";
  }
}

async function showAudit(application: ApplicationView): Promise<void> {
  if (!selectedTenant.value) {
    return;
  }
  try {
    audits.value = await getApplicationAudit(
      apiBase,
      selectedTenant.value.id,
      application.id,
      token(),
    );
    auditApplication.value = application;
  } catch (error) {
    appError.value = error instanceof PlatformApiError ? error.message : "审计加载失败";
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
          <th scope="col">操作</th>
        </tr>
      </thead>
      <tbody>
        <tr v-for="tenant in tenants" :key="tenant.id">
          <td data-label="名称">{{ tenant.name }}</td>
          <td data-label="标识">{{ tenant.slug }}</td>
          <td data-label="状态"><StatusLabel :status="tenant.status" :labels="{ ACTIVE: '已启用', SUSPENDED: '已停用' }" /></td>
          <td data-label="创建时间">{{ formatTime(tenant.createdAt) }}</td>
          <td data-label="操作">
            <button class="link-button" type="button" @click="openApplications(tenant)">
              开发者应用
            </button>
          </td>
        </tr>
      </tbody>
    </table>
    <div v-if="tenants.length > 0 || tenantPage > 0" class="pager">
      <button type="button" :disabled="tenantPage === 0" @click="changeTenantPage(-1)">
        上一页
      </button>
      <span>第 {{ tenantPage + 1 }} 页</span>
      <button
        type="button"
        :disabled="tenants.length < tenantPageSize"
        @click="changeTenantPage(1)"
      >
        下一页
      </button>
    </div>

    <section v-if="selectedTenant" class="apps-panel">
      <header class="apps-panel__header">
        <h2 class="apps-panel__title">开发者应用 · {{ selectedTenant.name }}</h2>
        <button class="link-button" type="button" @click="selectedTenant = null">关闭</button>
      </header>
      <form class="tenant-form" @submit.prevent="submitApplication">
        <label class="tenant-form__field">
          <span>应用名称</span>
          <input v-model="appName" name="appName" required maxlength="100" placeholder="移动端应用" />
        </label>
        <button class="tenant-form__submit" type="submit" :disabled="appSubmitting">
          {{ appSubmitting ? "创建中" : "创建应用" }}
        </button>
      </form>
      <p v-if="appError" class="form-error" role="alert">{{ appError }}</p>
      <p v-if="createdApiKey" class="api-key-once" role="status">
        新应用 API Key（只显示一次）：<code>{{ createdApiKey }}</code>
      </p>
      <StateBlock v-if="appState === 'loading'" kind="loading" />
      <StateBlock
        v-else-if="appState === 'error'"
        kind="error"
        title="应用加载失败"
        :message="appError"
        @retry="loadApplications"
      />
      <StateBlock v-else-if="applications.length === 0" kind="empty" title="暂无开发者应用" />
      <table v-else class="data-table">
        <thead>
          <tr>
            <th scope="col">名称</th>
            <th scope="col">客户端 ID</th>
            <th scope="col">状态</th>
            <th scope="col">创建时间</th>
            <th scope="col">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="application in applications" :key="application.id">
            <td data-label="名称">{{ application.name }}</td>
            <td data-label="客户端 ID" class="mono">{{ application.clientId }}</td>
            <td data-label="状态"><StatusLabel :status="application.status" :labels="{ ACTIVE: '已启用', DISABLED: '已停用' }" /></td>
            <td data-label="创建时间">{{ formatTime(application.createdAt) }}</td>
            <td data-label="操作">
              <button
                class="link-button"
                type="button"
                @click="confirmThen(() => rotate(application), '轮换该应用密钥？旧密钥立即失效。')"
              >
                轮换密钥
              </button>
              <button
                v-if="application.status === 'ACTIVE'"
                class="link-button"
                type="button"
                @click="confirmThen(() => disable(application), '停用该应用？停用后调用立即失败。')"
              >
                停用
              </button>
              <button class="link-button" type="button" @click="showAudit(application)">
                审计
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <div v-if="applications.length > 0 || appPage > 0" class="pager">
        <button type="button" :disabled="appPage === 0" @click="changeAppPage(-1)">
          上一页
        </button>
        <span>第 {{ appPage + 1 }} 页</span>
        <button
          type="button"
          :disabled="applications.length < appPageSize"
          @click="changeAppPage(1)"
        >
          下一页
        </button>
      </div>
      <section v-if="auditApplication" class="audit-panel">
        <header class="apps-panel__header">
          <h3 class="apps-panel__title">操作审计 · {{ auditApplication.name }}</h3>
          <button class="link-button" type="button" @click="auditApplication = null">
            关闭
          </button>
        </header>
        <StateBlock v-if="audits.length === 0" kind="empty" title="暂无审计记录" />
        <table v-else class="data-table">
          <thead>
            <tr>
              <th scope="col">操作</th>
              <th scope="col">操作人</th>
              <th scope="col">时间</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="audit in audits" :key="audit.id">
              <td data-label="操作">{{ audit.action }}</td>
              <td data-label="操作人">{{ audit.actor }}</td>
              <td data-label="时间">{{ formatTime(audit.createdAt) }}</td>
            </tr>
          </tbody>
        </table>
      </section>
    </section>

    <section v-if="selectedTenant" class="apps-panel">
      <header class="apps-panel__header">
        <h2 class="apps-panel__title">成员 · {{ selectedTenant.name }}</h2>
      </header>
      <form class="tenant-form" @submit.prevent="submitMember">
        <label class="tenant-form__field">
          <span>用户 ID</span>
          <input v-model="memberUserId" required />
        </label>
        <label class="tenant-form__field">
          <span>角色</span>
          <select v-model="memberRole">
            <option value="OWNER">所有者</option>
            <option value="ADMIN">管理员</option>
            <option value="MEMBER">成员</option>
          </select>
        </label>
        <button class="tenant-form__submit" type="submit" :disabled="memberSubmitting">
          {{ memberSubmitting ? "添加中" : "添加成员" }}
        </button>
      </form>
      <p v-if="memberError" class="form-error" role="alert">{{ memberError }}</p>
      <StateBlock v-if="memberState === 'loading'" kind="loading" />
      <StateBlock
        v-else-if="memberState === 'error'"
        kind="error"
        title="成员加载失败"
        :message="memberError"
        @retry="loadMembers"
      />
      <StateBlock v-else-if="members.length === 0" kind="empty" title="暂无成员" />
      <table v-else class="data-table">
        <thead>
          <tr>
            <th scope="col">用户 ID</th>
            <th scope="col">角色</th>
            <th scope="col">状态</th>
            <th scope="col">创建时间</th>
            <th scope="col">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="member in members" :key="member.id">
            <td data-label="用户 ID" class="mono">{{ member.userId }}</td>
            <td data-label="角色">
              <select :value="member.role" @change="onMemberRoleChanged(member, $event)">
                <option value="OWNER">所有者</option>
                <option value="ADMIN">管理员</option>
                <option value="MEMBER">成员</option>
              </select>
            </td>
            <td data-label="状态"><StatusLabel :status="member.status" :labels="{ ACTIVE: '已启用' }" /></td>
            <td data-label="创建时间">{{ formatTime(member.createdAt) }}</td>
            <td data-label="操作">
              <button
                type="button"
                class="link-button"
                @click="removeMember(member)"
              >移除</button>
            </td>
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
  margin: 0;
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
}

.page-header {
  margin-bottom: var(--bz-space-4);
}

.pager {
  display: flex;
  align-items: center;
  gap: var(--bz-space-3);
  margin-top: var(--bz-space-3);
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

.apps-panel {
  margin-top: var(--bz-space-5);
}

.apps-panel__header {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  margin-bottom: var(--bz-space-3);
}

.apps-panel__title {
  margin: 0;
  font-size: var(--bz-text-lg);
}

.audit-panel {
  margin-top: var(--bz-space-4);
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

.link-button {
  border: none;
  background: none;
  padding: 0;
  color: var(--bz-color-accent);
  font-size: var(--bz-text-sm);
  cursor: pointer;
}

.link-button:hover {
  text-decoration: underline;
}

.mono {
  font-family: var(--bz-font-mono);
  word-break: break-all;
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
