<script setup lang="ts">
/**
 * 开发者注册页。
 *
 * 提交后只显示受理提示，不直接登录；验证邮件到达后通过链接回到验证页。
 */
import { ref } from "vue";
import { RouterLink } from "vue-router";
import { register } from "@barezen/api-client";
import { PlatformApiError, isUpstreamFailure } from "@barezen/shared-utils";
import logo from "/favicon.png";

const apiBase = import.meta.env.VITE_API_BASE ?? "";
const email = ref("");
const password = ref("");
const displayName = ref("");
const submitting = ref(false);
const errorMessage = ref("");
const accepted = ref(false);

async function submit(): Promise<void> {
  if (submitting.value) {
    return;
  }
  errorMessage.value = "";
  submitting.value = true;
  try {
    await register(apiBase, {
      email: email.value.trim(),
      password: password.value,
      displayName: displayName.value.trim(),
    });
    accepted.value = true;
  } catch (error) {
    errorMessage.value = error instanceof PlatformApiError && !isUpstreamFailure(error)
      ? error.message
      : "注册服务暂时不可用，请稍后重试";
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <section class="login">
    <div class="login__card">
      <img :src="logo" alt="BareZen" class="login__logo" />
      <h1 class="login__title">注册开发者账号</h1>
      <p class="login__text">注册后需要打开验证邮件完成邮箱验证，验证通过才能登录。</p>

      <div v-if="accepted" class="login__notice" role="status">
        <p>如果邮箱可用，验证邮件已发送，请查收邮件并完成验证。</p>
        <RouterLink to="/login" class="login__link">返回登录</RouterLink>
      </div>

      <form v-else class="login__form" @submit.prevent="submit">
        <label class="login__field">
          <span>邮箱</span>
          <input v-model="email" type="email" name="email" required autocomplete="username" />
        </label>
        <label class="login__field">
          <span>显示名称</span>
          <input v-model="displayName" name="displayName" required maxlength="100" />
        </label>
        <label class="login__field">
          <span>密码</span>
          <input
            v-model="password"
            type="password"
            name="password"
            required
            minlength="8"
            maxlength="72"
            autocomplete="new-password"
          />
        </label>
        <p class="login__hint">密码 8 到 72 位，必须同时包含字母和数字。</p>
        <p v-if="errorMessage" class="login__error" role="alert">{{ errorMessage }}</p>
        <button class="login__submit" type="submit" :disabled="submitting">
          {{ submitting ? "提交中" : "注册" }}
        </button>
        <RouterLink to="/login" class="login__link">已有账号，去登录</RouterLink>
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

.login__hint {
  margin: 0;
  color: var(--bz-color-text-muted);
  font-size: var(--bz-text-xs);
}

.login__notice {
  display: flex;
  flex-direction: column;
  gap: var(--bz-space-3);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.login__link {
  color: var(--bz-color-accent);
  font-size: var(--bz-text-sm);
  text-align: center;
  text-decoration: none;
}
</style>
