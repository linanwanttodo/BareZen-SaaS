<script setup lang="ts">
/**
 * 邮箱验证页。
 *
 * 从查询串读取令牌并调用验证接口；成功提示去登录，失败提示链接无效。
 */
import { onMounted, ref } from "vue";
import { RouterLink, useRoute } from "vue-router";
import { verifyEmail } from "@barezen/api-client";
import { PlatformApiError } from "@barezen/shared-utils";
import logo from "/favicon.png";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const route = useRoute();
const state = ref<"loading" | "success" | "error">("loading");
const errorMessage = ref("");

onMounted(async () => {
  const raw = route.query.token;
  const token = Array.isArray(raw) ? raw[0] : raw;
  if (!token) {
    state.value = "error";
    errorMessage.value = "验证链接缺少令牌，请重新打开邮件中的链接。";
    return;
  }
  try {
    await verifyEmail(apiBase, token);
    state.value = "success";
  } catch (error) {
    state.value = "error";
    errorMessage.value = error instanceof PlatformApiError
      ? error.message
      : "验证失败，请稍后重试或重新注册。";
  }
});
</script>

<template>
  <section class="login">
    <div class="login__card">
      <img :src="logo" alt="BareZen" class="login__logo" />
      <h1 class="login__title">邮箱验证</h1>
      <p v-if="state === 'loading'" class="login__text">正在验证，请稍候。</p>
      <div v-else-if="state === 'success'" class="login__notice" role="status">
        <p>邮箱验证成功，现在可以登录开发者门户。</p>
        <RouterLink to="/login" class="login__link">去登录</RouterLink>
      </div>
      <div v-else class="login__notice" role="alert">
        <p class="login__error">{{ errorMessage }}</p>
        <RouterLink to="/register" class="login__link">重新注册</RouterLink>
      </div>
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
  margin: 0;
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-sm);
  text-align: center;
}

.login__notice {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-3);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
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
