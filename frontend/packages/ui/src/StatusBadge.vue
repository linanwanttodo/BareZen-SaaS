<script setup lang="ts">
import type { PlatformServiceStatus } from "@barezen/shared-types";

/**
 * 服务状态徽标。
 *
 * 软底胶囊 + 状态点，颜色与状态胶囊一致；状态文字与后端枚举一致，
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
  gap: 6px;
  padding: 1px 8px;
  border-radius: var(--bz-radius-pill);
  background: var(--bz-color-bg-chip);
  color: var(--bz-color-text-secondary);
  font-size: var(--bz-text-xs);
  line-height: 20px;
  white-space: nowrap;
}

.bz-status-badge__dot {
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
  opacity: 0.75;
}

.bz-status-badge[data-status="UP"] {
  background: var(--bz-color-up-soft);
  color: var(--bz-color-up);
}

.bz-status-badge[data-status="DOWN"] {
  background: var(--bz-color-down-soft);
  color: var(--bz-color-down);
}

.bz-status-badge[data-status="UNKNOWN"] {
  background: var(--bz-color-warn-soft);
  color: var(--bz-color-warn);
}
</style>
