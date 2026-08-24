<script setup lang="ts">
/**
 * 单折线趋势图。
 *
 * 纯 SVG 绘制，点带标题提示；用于展示每日成功金额等单序列数据。
 */
import { computed } from "vue";

const props = defineProps<{
  days: string[];
  label: string;
  values: number[];
  format: (value: number) => string;
}>();

const plotWidth = 720;
const plotHeight = 168;
const axisHeight = 22;
const topPadding = 10;

const maxValue = computed(() => Math.max(1, ...props.values));

const points = computed(() =>
  props.values.map((value, index) => {
    const step = plotWidth / Math.max(1, props.days.length - 1);
    const x = index * step;
    const y = topPadding + plotHeight - (value / maxValue.value) * plotHeight;
    return { x, y, value, day: props.days[index] ?? "" };
  }),
);

const path = computed(() =>
  points.value.map((point) => `${point.x},${point.y}`).join(" "),
);

const labelIndexes = computed(() => {
  const step = Math.max(1, Math.ceil(props.days.length / 7));
  const last = props.days.length - 1;
  if (last < 0) {
    return [];
  }
  const result: number[] = [];
  for (let i = last; i >= 0; i -= step) {
    result.push(i);
  }
  return result.reverse();
});

function shortDay(day: string): string {
  return day.slice(5);
}
</script>

<template>
  <svg
    class="trend-line"
    :viewBox="`0 0 ${plotWidth} ${topPadding + plotHeight + axisHeight}`"
    role="img"
    :aria-label="`${label}趋势折线图`"
  >
    <line
      v-for="ratio in [0, 0.5, 1]"
      :key="ratio"
      :x1="0"
      :x2="plotWidth"
      :y1="topPadding + plotHeight - ratio * plotHeight"
      :y2="topPadding + plotHeight - ratio * plotHeight"
      class="trend-line__grid"
    />
    <polyline :points="path" class="trend-line__stroke" />
    <circle
      v-for="point in points"
      :key="point.day"
      :cx="point.x"
      :cy="point.y"
      r="2.5"
      class="trend-line__dot"
    >
      <title>{{ point.day }} {{ label }} {{ format(point.value) }}</title>
    </circle>
    <text
      v-for="index in labelIndexes"
      :key="days[index]"
      :x="points[index]?.x ?? 0"
      :y="plotHeight + axisHeight + topPadding"
      class="trend-line__label"
      :text-anchor="index === 0 ? 'start' : index === days.length - 1 ? 'end' : 'middle'"
    >
      {{ shortDay(days[index]) }}
    </text>
  </svg>
</template>

<style scoped>
.trend-line {
  width: 100%;
  height: auto;
  display: block;
}

.trend-line__grid {
  stroke: var(--bz-color-border);
  stroke-width: 1;
}

.trend-line__stroke {
  fill: none;
  stroke: var(--bz-color-accent);
  stroke-width: 2;
  stroke-linejoin: round;
  stroke-linecap: round;
}

.trend-line__dot {
  fill: var(--bz-color-bg);
  stroke: var(--bz-color-accent);
  stroke-width: 1.5;
}

.trend-line__label {
  fill: var(--bz-color-text-muted);
  font-size: 11px;
  font-family: var(--bz-font-mono);
}
</style>
