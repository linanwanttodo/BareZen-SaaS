<script setup lang="ts">
/**
 * 状态胶囊。
 *
 * 状态色以软底 + 深色文字呈现，与开发者工具控制台一致；颜色按状态族归并，
 * 未覆盖的状态显示中性灰胶囊。
 */
import { computed } from "vue";

const props = defineProps<{
  status: string;
  labels?: Record<string, string>;
}>();

const defaultLabels: Record<string, string> = {
  ACTIVE: "生效中",
  INACTIVE: "未启用",
  DISABLED: "已停用",
  SUSPENDED: "已停用",
  ARCHIVED: "已归档",
  DRAFT: "草稿",
  OPEN: "待支付",
  PAID: "已支付",
  PARTIALLY_REFUNDED: "部分退款",
  REFUNDED: "已退款",
  VOID: "已作废",
  CANCELED: "已取消",
  TRIALING: "试用中",
  PAUSED: "已暂停",
  PAST_DUE: "已逾期",
  EXPIRED: "已过期",
  INCOMPLETE: "未完成",
  PENDING: "待处理",
  PENDING_VERIFICATION: "待验证",
  SENDING: "发送中",
  DELIVERED: "已投递",
  RETRYING: "重试中",
  EXHAUSTED: "已耗尽",
  SUCCEEDED: "成功",
  FAILED: "失败",
  SENT: "已发送",
  REQUIRES_CONFIRMATION: "待确认",
  COMPLETED: "已完成",
  UP: "运行中",
  DOWN: "不可用",
  UNKNOWN: "未知",
};

const positive = new Set(["ACTIVE", "PAID", "SUCCEEDED", "SENT", "DELIVERED",
  "COMPLETED", "UP"]);
const warning = new Set(["PENDING", "PENDING_VERIFICATION", "TRIALING", "PAUSED",
  "PAST_DUE", "RETRYING", "REQUIRES_CONFIRMATION", "OPEN", "UNKNOWN"]);
const negative = new Set(["FAILED", "EXPIRED", "DISABLED", "SUSPENDED", "VOID",
  "CANCELED", "EXHAUSTED", "DOWN"]);

const label = computed(() => props.labels?.[props.status]
  ?? defaultLabels[props.status] ?? props.status);
const tone = computed(() => {
  if (positive.has(props.status)) {
    return "up";
  }
  if (negative.has(props.status)) {
    return "down";
  }
  if (warning.has(props.status)) {
    return "warn";
  }
  return "neutral";
});
</script>

<template>
  <span class="bz-status-label" :data-tone="tone">{{ label }}</span>
</template>

<style scoped>
.bz-status-label {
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

.bz-status-label::before {
  content: "";
  width: 5px;
  height: 5px;
  border-radius: 50%;
  background: currentColor;
  opacity: 0.75;
}

.bz-status-label[data-tone="up"] {
  background: var(--bz-color-up-soft);
  color: var(--bz-color-up);
}

.bz-status-label[data-tone="down"] {
  background: var(--bz-color-down-soft);
  color: var(--bz-color-down);
}

.bz-status-label[data-tone="warn"] {
  background: var(--bz-color-warn-soft);
  color: var(--bz-color-warn);
}
</style>
