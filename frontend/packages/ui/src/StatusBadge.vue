<script setup lang="ts">
import type { PlatformServiceStatus } from "@barezen/shared-types";

/**
 * 服务状态徽标。
 *
 * 只用中性色与三种状态色，不使用装饰动画。状态文字与后端枚举一致，
 * 便于辅助技术朗读。
 */
defineProps<{
  status: PlatformServiceStatus;
}>();

const labels: Record<PlatformServiceStatus, string> = {
  UP: "运行中",
  DOWN: "不可用",
  UNKNOWN: "未知",
};

function labelOf(status: PlatformServiceStatus): string {
  return labels[status];
}
</script>

<template>
  <span class="bz-status-badge" :data-status="status">
    <span class="bz-status-badge__dot" aria-hidden="true"></span>
    <span>{{ labelOf(status) }}</span>
  </span>
</template>

<style scoped>
.bz-status-badge {
  display: inline-flex;
  align-items: center;
  gap: var(--bz-space-2);
  font-size: var(--bz-text-sm);
  color: var(--bz-color-text);
  white-space: nowrap;
}

.bz-status-badge__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--bz-color-unknown);
}

.bz-status-badge[data-status="UP"] .bz-status-badge__dot {
  background: var(--bz-color-up);
}

.bz-status-badge[data-status="DOWN"] .bz-status-badge__dot {
  background: var(--bz-color-down);
}
</style>
