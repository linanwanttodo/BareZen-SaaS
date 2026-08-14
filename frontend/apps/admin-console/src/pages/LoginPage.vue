<script setup lang="ts">
/**
 * 管理后台登录页。
 *
 * 只提交真实登录接口；后端不可用时显示错误状态，不伪造登录成功。
 */
import { ref } from "vue";
import { useRouter } from "vue-router";
import { login } from "@barezen/api-client";
import { PlatformApiError, isUpstreamFailure } from "@barezen/shared-utils";
import { saveSession } from "@/auth";
import logo from "/favicon.png";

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
    <section class="login-brand" aria-hidden="true">
      <div class="login-brand__inner">
        <img :src="logo" alt="BareZen" class="login-brand__logo" />
        <h1 class="login-brand__title">BareZen-SaaS</h1>
        <p class="login-brand__text">订阅、计费、支付与权益管理平台</p>
      </div>
    </section>

    <section class="login-panel">
      <form class="login-form" @submit.prevent="submit">
        <header class="login-form__header">
          <h2 class="login-form__title">登录管理后台</h2>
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
    </section>
  </div>
</template>

<style scoped>
.login-page {
  display: grid;
  grid-template-columns: minmax(0, 1.1fr) minmax(360px, 0.9fr);
  min-height: 100vh;
  background: var(--bz-color-bg);
}

.login-brand {
  display: flex;
  align-items: center;
  justify-content: center;
  background: var(--bz-color-bg-nav);
  color: var(--bz-color-text-inverse);
  border-right: var(--bz-border-width) solid var(--bz-color-border);
}

.login-brand__inner {
  max-width: 360px;
  padding: var(--bz-space-6);
}

.login-brand__logo {
  width: 56px;
  height: 56px;
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg);
}

.login-brand__title {
  margin: var(--bz-space-5) 0 var(--bz-space-2);
  font-size: var(--bz-text-xl);
  font-weight: 600;
}

.login-brand__text {
  margin: 0;
  font-size: var(--bz-text-base);
  line-height: 1.6;
  color: var(--bz-color-text-inverse-muted);
}

.login-panel {
  display: flex;
  align-items: center;
  justify-content: center;
  padding: var(--bz-space-6);
}

.login-form {
  width: 100%;
  max-width: 360px;
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-4);
}

.login-form__header {
  margin-bottom: var(--bz-space-1);
}

.login-form__title {
  margin: 0;
  font-size: var(--bz-text-xl);
  font-weight: 600;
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
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  color: var(--bz-color-text);
  font-size: var(--bz-text-base);
}

.login-field__input:focus {
  border-color: var(--bz-color-accent);
}

.login-error {
  margin: 0;
  padding: var(--bz-space-2) var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-down);
  border-radius: var(--bz-radius-sm);
  color: var(--bz-color-down);
  font-size: var(--bz-text-sm);
}

.login-submit {
  height: 40px;
  border: none;
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-accent);
  color: #ffffff;
  font-size: var(--bz-text-base);
  cursor: pointer;
}

.login-submit:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.login-hint {
  margin: 0;
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
  line-height: 1.5;
}

@media (max-width: 860px) {
  .login-page {
    grid-template-columns: 1fr;
  }

  .login-brand {
    padding: var(--bz-space-5) 0;
  }

  .login-brand__inner {
    display: flex;
    align-items: center;
    gap: var(--bz-space-3);
    padding: 0 var(--bz-space-5);
  }

  .login-brand__title {
    margin: 0;
  }

  .login-brand__text {
    display: none;
  }
}
</style>