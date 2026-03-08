<script setup lang="ts">
/**
 * 结账页。
 *
 * 状态优先级：
 * 1. 环境配置加载中 -> Loading 页。
 * 2. 环境配置失败 -> Error 页与重试。
 * 3. Session ID 缺失或格式非法 -> 「Session 无效或已过期」，不显示价格。
 * 4. Session ID 合法但支付会话 API 未实现 -> 「结账会话尚未接入」，
 *    不伪造商品、金额或支付结果，也不收集卡号等敏感信息。
 */
import { computed, onMounted, ref } from "vue";
import { useRoute } from "vue-router";
import { getPlatformEnvironment } from "@barezen/api-client";
import type { PlatformEnvironmentResponse } from "@barezen/shared-types";
import { StateBlock } from "@barezen/ui";

const route = useRoute();
const envState = ref<"loading" | "ready" | "error">("loading");
const environment = ref<PlatformEnvironmentResponse | null>(null);

const sessionId = computed(() => {
  const raw = route.params.sessionId;
  const value = Array.isArray(raw) ? raw[0] : raw;
  if (!value) {
    return null;
  }
  // 只接受服务端生成的会话标识形态：字母数字与连字符，长度受限
  return /^[A-Za-z0-9_-]{8,64}$/.test(value) ? value : null;
});

async function loadEnvironment() {
  envState.value = "loading";
  try {
    environment.value = await getPlatformEnvironment(
      import.meta.env.VITE_API_BASE ?? "",
    );
    envState.value = "ready";
  } catch {
    envState.value = "error";
  }
}

onMounted(loadEnvironment);
</script>

<template>
  <div class="checkout">
    <StateBlock
      v-if="envState === 'loading'"
      kind="loading"
      title="正在加载结账环境"
    />
    <StateBlock
      v-else-if="envState === 'error'"
      kind="error"
      title="结账环境加载失败"
      @retry="loadEnvironment"
    />
    <div v-else class="checkout__card">
      <p class="checkout__brand">BareZen 安全结账</p>

      <StateBlock
        v-if="!sessionId"
        kind="empty"
        title="Session 无效或已过期"
        message="请从商户页面重新发起购买，不要手动输入链接。"
      />
      <StateBlock
        v-else
        kind="empty"
        title="结账会话尚未接入"
        :message="`会话 ${sessionId} 有效，但支付会话接口尚未开放。当前页面不收集任何支付信息。`"
      />
    </div>
  </div>
</template>

<style scoped>
.checkout {
  width: 100%;
  max-width: 480px;
  padding: var(--bz-space-5);
  display: flex;
  flex-direction: column;
  justify-content: center;
}

.checkout__card {
  padding: var(--bz-space-6);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg);
}

.checkout__brand {
  margin: 0 0 var(--bz-space-5);
  font-size: var(--bz-text-lg);
  font-weight: 600;
  text-align: center;
}
</style>
