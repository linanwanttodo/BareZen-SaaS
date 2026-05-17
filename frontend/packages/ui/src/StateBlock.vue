<script setup lang="ts">
/**
 * 加载、空、错误三种状态的统一展示。
 *
 * 错误状态提供重试按钮；按钮点击必须绑定真实重试逻辑，不允许死按钮。
 */
withDefaults(
  defineProps<{
    kind: "loading" | "empty" | "error";
    title?: string;
    message?: string;
  }>(),
  {
    title: "",
    message: "",
  },
);

const emit = defineEmits<{ retry: [] }>();

const defaults = {
  loading: { title: "加载中", message: "正在获取数据…" },
  empty: { title: "暂无数据", message: "当前没有可展示的内容。" },
  error: { title: "加载失败", message: "请求未成功，请稍后重试。" },
} as const;
</script>

<template>
  <div class="bz-state" :data-kind="kind" :role="kind === 'error' ? 'alert' : 'status'">
    <p class="bz-state__title">{{ title || defaults[kind].title }}</p>
    <p class="bz-state__message">{{ message || defaults[kind].message }}</p>
    <button v-if="kind === 'error'" type="button" class="bz-state__retry" @click="emit('retry')">
      重试
    </button>
  </div>
</template>

<style scoped>
.bz-state {
  padding: var(--bz-space-6);
  border: var(--bz-border-width) solid var(--bz-color-border);
  border-radius: var(--bz-radius-md);
  background: var(--bz-color-bg);
  text-align: center;
}

.bz-state[data-kind="error"] {
  background: var(--bz-color-error-bg);
  border-color: var(--bz-color-error-border);
}

.bz-state__title {
  margin: 0 0 var(--bz-space-2);
  font-size: var(--bz-text-lg);
  font-weight: 600;
  color: var(--bz-color-text);
}

.bz-state__message {
  margin: 0;
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text-secondary);
}

.bz-state__retry {
  margin-top: var(--bz-space-4);
  padding: var(--bz-space-2) var(--bz-space-4);
  border: var(--bz-border-width) solid var(--bz-color-accent);
  border-radius: var(--bz-radius-sm);
  background: var(--bz-color-bg);
  color: var(--bz-color-accent);
  font-size: var(--bz-text-sm);
  cursor: pointer;
}

.bz-state__retry:hover {
  background: var(--bz-color-accent);
  color: #ffffff;
}

.bz-state__retry:focus-visible {
  outline: 2px solid var(--bz-color-accent-strong);
  outline-offset: 2px;
}
</style>
