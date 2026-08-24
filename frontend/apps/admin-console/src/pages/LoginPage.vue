<script setup lang="ts">
/**
 * 管理后台登录页。
 */
import { ref } from "vue";
import { useRouter } from "vue-router";
import { login } from "@barezen/api-client";
import { PlatformApiError, isUpstreamFailure } from "@barezen/shared-utils";
import { saveSession } from "@/auth";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const isDev = import.meta.env.DEV;
const router = useRouter();

const email = ref("");
const password = ref("");
const submitting = ref(false);
const errorMessage = ref("");

async function submit(): Promise<void> {
  if (submitting.value) {
    return;
  }
  errorMessage.value = "";
  submitting.value = true;
  try {
    const response = await login(apiBase, {
      email: email.value.trim(),
      password: password.value,
    });
    saveSession(response);
    await router.replace("/dashboard");
  } catch (error) {
    if (error instanceof PlatformApiError && !isUpstreamFailure(error) && error.message) {
      errorMessage.value = error.message;
    } else {
      errorMessage.value = "登录服务暂时不可用，请稍后重试";
    }
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <div class="login-page">
    <section class="login-visual">
      <div class="login-visual__inner">
        <img src="/login-visual.png" alt="BareZen" class="login-visual__img" />
        <p class="login-visual__caption">订阅、计费、支付与权益管理平台</p>
      </div>
    </section>

    <section class="login-form-panel">
      <div class="login-form-wrap">
        <form class="login-form" @submit.prevent="submit">
          <header class="login-form__header">
            <h1 class="login-form__title">登录管理后台</h1>
            <p class="login-form__subtitle">使用平台管理员账号登录</p>
          </header>

          <label class="login-field">
            <span class="login-field__label">邮箱</span>
            <input
              v-model="email"
              class="login-field__input"
              type="email"
              name="email"
              autocomplete="username"
              required
              placeholder="admin@barezen.local"
            />
          </label>

          <label class="login-field">
            <span class="login-field__label">密码</span>
            <input
              v-model="password"
              class="login-field__input"
              type="password"
              name="password"
              autocomplete="current-password"
              required
              maxlength="72"
              placeholder="输入密码"
            />
          </label>

          <p v-if="errorMessage" class="login-error" role="alert">{{ errorMessage }}</p>

          <button class="login-submit" type="submit" :disabled="submitting">
            {{ submitting ? "登录中" : "登录" }}
          </button>

          <p v-if="isDev" class="login-hint">
            本地开发演示账号：admin@barezen.local，密码见根目录 README。
          </p>
        </form>
        <p class="login-copyright">BareZen-SaaS · 订阅与计费基础设施</p>
      </div>
    </section>
  </div>
</template>

<style scoped>
.login-page {
  position: relative;
  min-height: 100vh;
  overflow: hidden;
  background: var(--bz-color-bg);
}

.login-visual,
.login-form-panel {
  position: absolute;
  top: 0;
  bottom: 0;
  width: 50%;
}

.login-visual {
  left: 0;
  display: flex;
  align-items: center;
  justify-content: center;
}

.login-visual__inner {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--bz-space-4);
  padding: var(--bz-space-6);
}

.login-visual__img {
  width: min(56vh, 420px);
  max-width: 80%;
  height: auto;
}

.login-visual__caption {
  margin: 0;
  font-size: var(--bz-text-base);
  color: var(--bz-color-text-secondary);
  letter-spacing: 0.02em;
}

.login-form-panel {
  left: 50%;
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--bz-space-6);
  overflow-y: auto;
  background: var(--bz-color-bg);
}

.login-form-wrap {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-5);
  width: 100%;
  max-width: 360px;
}

.login-form {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-4);
}

.login-form__header {
  margin-bottom: var(--bz-space-2);
}

.login-form__title {
  margin: 0;
  font-size: var(--bz-text-2xl);
  font-weight: 600;
  letter-spacing: -0.01em;
}

.login-form__subtitle {
  margin: var(--bz-space-1) 0 0;
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
}

.login-field {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-1);
}

.login-field__label {
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.login-field__input {
  height: 40px;
  padding: 0 var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-border-strong);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  color: var(--bz-color-text);
  font-size: var(--bz-text-base);
}

.login-field__input:focus {
  border-color: var(--bz-color-accent);
  outline: none;
}

.login-error {
  margin: 0;
  padding: var(--bz-space-2) var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-error-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-error-bg);
  color: var(--bz-color-down);
  font-size: var(--bz-text-sm);
}

.login-submit {
  height: 40px;
  border: none;
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-ink);
  color: #ffffff;
  font-size: var(--bz-text-base);
  cursor: pointer;
}

.login-submit:hover:not(:disabled) {
  background: var(--bz-color-ink-hover);
}

.login-submit:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.login-hint {
  margin: 0;
  color: var(--bz-color-text-muted);
  font-size: var(--bz-text-sm);
  line-height: 1.5;
}

.login-copyright {
  margin: 0;
  text-align: center;
  font-size: var(--bz-text-xs);
  color: var(--bz-color-text-muted);
}

@media (max-width: 900px) {
  .login-visual {
    display: none;
  }

  .login-form-panel {
    left: 0;
    width: 100%;
  }
}
</style>
