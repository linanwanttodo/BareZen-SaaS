<script setup lang="ts">
/**
 * 状态中文标签。
 *
 * 默认映射覆盖平台常见枚举；个别域用 labels 覆盖即可，避免每个页面各自维护一份。
 */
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

function labelOf(status: string): string {
  return props.labels?.[status] ?? defaultLabels[status] ?? status;
}
</script>

<template>
  <span class="bz-status-label">{{ labelOf(status) }}</span>
</template>

<style scoped>
.bz-status-label {
  white-space: nowrap;
}
</style>
