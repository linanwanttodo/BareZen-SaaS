<script setup lang="ts">
/**
 * 通知模板与消息。
 *
 * 默认使用 logging 渠道；配置 barezen.notification.provider=smtp 后使用 SMTP。
 */
import { ref } from "vue";
import {
  createNotificationMessage,
  createNotificationTemplate,
  getNotificationMessages,
  getNotificationTemplates,
  sendNotificationMessage,
} from "@barezen/api-client";
import type {
  NotificationMessageView,
  NotificationTemplateView,
} from "@barezen/shared-types";
import { PlatformApiError } from "@barezen/shared-utils";
import { StateBlock, StatusLabel } from "@barezen/ui";
import { readSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const tenantId = ref("00000000-0000-0000-0000-000000000201");
const templates = ref<NotificationTemplateView[]>([]);
const templatePage = ref(0);
const templatePageSize = 20;
const messages = ref<NotificationMessageView[]>([]);
const messagePage = ref(0);
const messagePageSize = 20;
const state = ref<"idle" | "loading" | "ready" | "error">("idle");
const errorMessage = ref("");
const templateCode = ref("");
const templateSubject = ref("");
const templateBody = ref("");
const recipient = ref("demo-customer@barezen.local");
const messageTemplate = ref("");

function token(): string | undefined {
  return readSession()?.accessToken;
}

async function search(): Promise<void> {
  // 租户或模板变化后回到第一页，避免停留在旧租户的空页
  templatePage.value = 0;
  messagePage.value = 0;
  await load();
}

async function load(): Promise<void> {
  errorMessage.value = "";
  state.value = "loading";
  try {
    const [templateList, messageList] = await Promise.all([
      getNotificationTemplates(apiBase, token(), templatePage.value, templatePageSize),
      getNotificationMessages(apiBase, tenantId.value.trim(), token(),
        messagePage.value, messagePageSize),
    ]);
    templates.value = templateList;
    messages.value = messageList;
    if (!messageTemplate.value && templateList.length > 0) {
      messageTemplate.value = templateList[0].code;
    }
    state.value = "ready";
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "通知加载失败";
    state.value = "error";
  }
}

async function submitTemplate(): Promise<void> {
  errorMessage.value = "";
  try {
    await createNotificationTemplate(
      apiBase,
      {
        code: templateCode.value.trim(),
        channel: "EMAIL",
        subject: templateSubject.value.trim(),
        body: templateBody.value.trim(),
      },
      token(),
    );
    templateCode.value = "";
    templateSubject.value = "";
    templateBody.value = "";
    await load();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "创建模板失败";
  }
}

async function submitMessage(): Promise<void> {
  errorMessage.value = "";
  try {
    await createNotificationMessage(
      apiBase,
      {
        tenantId: tenantId.value.trim(),
        recipient: recipient.value.trim(),
        templateCode: messageTemplate.value.trim(),
      },
      token(),
    );
    messagePage.value = 0;
    await load();
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "创建消息失败";
  }
}

async function send(message: NotificationMessageView): Promise<void> {
  errorMessage.value = "";
  try {
    const updated = await sendNotificationMessage(apiBase, message.id, token());
    messages.value = messages.value.map((item) =>
      item.id === updated.id ? updated : item,
    );
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError ? error.message : "发送失败";
  }
}

async function changePage(delta: number): Promise<void> {
  const next = messagePage.value + delta;
  if (next < 0) {
    return;
  }
  messagePage.value = next;
  await load();
}

async function changeTemplatePage(delta: number): Promise<void> {
  const next = templatePage.value + delta;
  if (next < 0) {
    return;
  }
  templatePage.value = next;
  await load();
}

function formatTime(value: string | null): string {
  return value ? new Date(value).toLocaleString("zh-CN") : "-";
}
</script>

<template>
  <section>
    <h1 class="page-title">通知</h1>
    <p class="page-note">模板与消息保存在 notification_db；本地渠道只记录掩码后的收件人。</p>

    <form class="toolbar" @submit.prevent="search">
      <label>
        <span>租户 ID</span>
        <input v-model="tenantId" required />
      </label>
      <button type="submit">加载通知</button>
    </form>

    <form class="toolbar" @submit.prevent="submitTemplate">
      <label>
        <span>模板编码</span>
        <input v-model="templateCode" required pattern="[a-z][a-z0-9-]{1,48}" />
      </label>
      <label>
        <span>主题</span>
        <input v-model="templateSubject" required maxlength="200" />
      </label>
      <label>
        <span>正文</span>
        <input v-model="templateBody" required maxlength="5000" />
      </label>
      <button type="submit">创建模板</button>
    </form>

    <form class="toolbar" @submit.prevent="submitMessage">
      <label>
        <span>收件人</span>
        <input v-model="recipient" type="email" required />
      </label>
      <label>
        <span>模板</span>
        <select v-model="messageTemplate" required>
          <option v-for="template in templates" :key="template.id" :value="template.code">
            {{ template.code }}
          </option>
        </select>
      </label>
      <button type="submit">创建消息</button>
    </form>

    <p v-if="errorMessage" class="form-error" role="alert">{{ errorMessage }}</p>

    <StateBlock v-if="state === 'idle'" kind="empty" title="加载后查看通知" />
    <StateBlock v-else-if="state === 'loading'" kind="loading" />
    <StateBlock v-else-if="state === 'error'" kind="error" title="通知加载失败" @retry="load" />
    <template v-else>
      <h2 class="section-title">模板</h2>
      <table v-if="templates.length > 0" class="data-table">
        <thead>
          <tr>
            <th scope="col">编码</th>
            <th scope="col">渠道</th>
            <th scope="col">主题</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="template in templates" :key="template.id">
            <td data-label="编码">{{ template.code }}</td>
            <td data-label="渠道">{{ template.channel }}</td>
            <td data-label="主题">{{ template.subject }}</td>
          </tr>
        </tbody>
      </table>
      <p v-else class="page-note">尚未创建模板。</p>
      <div v-if="templates.length > 0 || templatePage > 0" class="pager">
        <button type="button" :disabled="templatePage === 0" @click="changeTemplatePage(-1)">
          上一页
        </button>
        <span>第 {{ templatePage + 1 }} 页</span>
        <button
          type="button"
          :disabled="templates.length < templatePageSize"
          @click="changeTemplatePage(1)"
        >
          下一页
        </button>
      </div>

      <h2 class="section-title">消息</h2>
      <table v-if="messages.length > 0" class="data-table">
        <thead>
          <tr>
            <th scope="col">收件人</th>
            <th scope="col">模板</th>
            <th scope="col">状态</th>
            <th scope="col">发送时间</th>
            <th scope="col">操作</th>
          </tr>
        </thead>
        <tbody>
          <tr v-for="message in messages" :key="message.id">
            <td data-label="收件人">{{ message.recipient }}</td>
            <td data-label="模板">{{ message.templateCode }}</td>
            <td data-label="状态"><StatusLabel :status="message.status" /></td>
            <td data-label="发送时间">{{ formatTime(message.sentAt) }}</td>
            <td data-label="操作">
              <button
                v-if="message.status !== 'SENT'"
                class="link-button"
                type="button"
                @click="send(message)"
              >
                发送
              </button>
            </td>
          </tr>
        </tbody>
      </table>
      <p v-else class="page-note">暂无消息。</p>
      <div v-if="messages.length > 0 || messagePage > 0" class="pager">
        <button type="button" :disabled="messagePage === 0" @click="changePage(-1)">
          上一页
        </button>
        <span>第 {{ messagePage + 1 }} 页</span>
        <button type="button" :disabled="messages.length < messagePageSize" @click="changePage(1)">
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

.section-title {
  margin: var(--bz-space-4) 0 var(--bz-space-2);
  font-size: var(--bz-text-lg);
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

.link-button {
  background: none;
  border: none;
  color: var(--bz-color-accent);
  cursor: pointer;
  font-size: var(--bz-text-sm);
  padding: 0;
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
