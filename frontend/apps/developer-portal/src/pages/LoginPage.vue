<script setup lang="ts">
/**
 * 开发者门户登录页。
 *
 * 使用平台账号登录，成功后返回工作区；失败显示统一错误文案。
 */
import { ref } from "vue";
import { RouterLink, useRouter } from "vue-router";
import { login } from "@barezen/api-client";
import { PlatformApiError, isUpstreamFailure } from "@barezen/shared-utils";
import { saveSession } from "@/auth";
import logo from "/favicon.png";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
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
    await router.replace("/workspace");
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError && !isUpstreamFailure(error)
      ? error.message
      : "登录服务暂时不可用，请稍后重试";
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <section class="login">
    <div class="login__card">
      <img :src="logo" alt="BareZen" class="login__logo" />
      <h1 class="login__title">登录开发者门户</h1>
      <p class="login__text">使用平台账号登录后查看租户与开发者应用。</p>
      <form class="login__form" @submit.prevent="submit">
        <label class="login__field">
          <span>邮箱</span>
          <input v-model="email" type="email" name="email" required autocomplete="username" />
        </label>
        <label class="login__field">
          <span>密码</span>
          <input
            v-model="password"
            type="password"
            name="password"
            required
            minlength="1"
            maxlength="72"
            autocomplete="current-password"
          />
        </label>
        <p v-if="errorMessage" class="login__error" role="alert">{{ errorMessage }}</p>
        <button class="login__submit" type="submit" :disabled="submitting">
          {{ submitting ? "登录中" : "登录" }}
        </button>
        <RouterLink to="/register" class="login__link">没有账号？注册</RouterLink>
      </form>
    </div>
  </section>
</template>

<style scoped>
.login {
  display: flex;
  justify-content: center;
  align-items: center;
  min-height: 100vh;
  background: var(--bz-color-bg-subtle);
  padding: var(--bz-space-5);
}

.login__card {
  width: 100%;
  max-width: 380px;
  padding: var(--bz-space-6);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg);
}

.login__logo {
  width: 48px;
  height: 48px;
  display: block;
  margin: 0 auto var(--bz-space-4);
}

.login__title {
  margin: 0 0 var(--bz-space-2);
  font-size: var(--bz-text-xl);
  text-align: center;
}

.login__text {
  margin: 0 0 var(--bz-space-5);
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
  text-align: center;
}

.login__form {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-3);
}

.login__field {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-1);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.login__field input {
  height: 36px;
  padding: 0 var(--bz-space-3);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-sm);
  font-size: var(--bz-text-base);
  color: var(--bz-color-text);
  background: var(--bz-color-bg);
}

.login__submit {
  height: 38px;
  border: none;
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-accent);
  color: #ffffff;
  font-size: var(--bz-text-base);
  cursor: pointer;
}

.login__submit:disabled {
  opacity: 0.6;
  cursor: not-allowed;
}

.login__error {
  margin: 0;
  color: var(--bz-color-down);
  font-size: var(--bz-text-sm);
}

.login__link {
  color: var(--bz-color-accent);
  font-size: var(--bz-text-sm);
  text-align: center;
  text-decoration: none;
}
</style>
