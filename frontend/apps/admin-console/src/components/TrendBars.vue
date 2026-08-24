<script setup lang="ts">
/**
 * 分组柱状趋势图。
 *
 * 纯 SVG 绘制，不引入图表库；高度按当日最大值归一，柱体带标题提示。
 */
import { computed } from "vue";

interface TrendSeries {
  label: string;
  values: number[];
  tone: "ink" | "muted";
}

const props = defineProps<{
  days: string[];
  series: TrendSeries[];
  format: (value: number) => string;
}>();

const plotWidth = 720;
const plotHeight = 168;
const axisHeight = 22;
const topPadding = 10;

const maxValue = computed(() => {
  const all = props.series.flatMap((item) => item.values);
  return Math.max(1, ...all);
});

const groupWidth = computed(() => plotWidth / Math.max(1, props.days.length));
const barWidth = computed(() => {
  const inner = groupWidth.value * 0.6;
  return Math.max(3, inner / Math.max(1, props.series.length));
});

interface Bar {
  key: string;
  x: number;
  y: number;
  width: number;
  height: number;
  tone: string;
  title: string;
}

const bars = computed<Bar[]>(() => {
  const result: Bar[] = [];
  const offset = (groupWidth.value - barWidth.value * props.series.length) / 2;
  props.days.forEach((day, dayIndex) => {
    props.series.forEach((item, seriesIndex) => {
      const value = item.values[dayIndex] ?? 0;
      const height = value <= 0 ? 0 : Math.max(2, (value / maxValue.value) * plotHeight);
      result.push({
        key: `${item.label}-${day}`,
        x: dayIndex * groupWidth.value + offset + seriesIndex * barWidth.value,
        y: topPadding + plotHeight - height,
        width: Math.max(2, barWidth.value - 2),
        height,
        tone: item.tone,
        title: `${day} ${item.label} ${props.format(value)}`,
      });
    });
  });
  return result;
});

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
    class="trend-bars"
    :viewBox="`0 0 ${plotWidth} ${topPadding + plotHeight + axisHeight}`"
    role="img"
    aria-label="趋势柱状图"
  >
    <line
      v-for="ratio in [0, 0.5, 1]"
      :key="ratio"
      :x1="0"
      :x2="plotWidth"
      :y1="topPadding + plotHeight - ratio * plotHeight"
      :y2="topPadding + plotHeight - ratio * plotHeight"
      class="trend-bars__grid"
    />
    <rect
      v-for="bar in bars"
      :key="bar.key"
      :x="bar.x"
      :y="bar.y"
      :width="bar.width"
      :height="bar.height"
      :class="['trend-bars__bar', `trend-bars__bar--${bar.tone}`]"
      rx="2"
    >
      <title>{{ bar.title }}</title>
    </rect>
    <text
      v-for="index in labelIndexes"
      :key="days[index]"
      :x="index * groupWidth + groupWidth / 2"
      :y="plotHeight + axisHeight + topPadding"
      class="trend-bars__label"
      text-anchor="middle"
    >
      {{ shortDay(days[index]) }}
    </text>
  </svg>
</template>

<style scoped>
.trend-bars {
  width: 100%;
  height: auto;
  display: block;
}

.trend-bars__grid {
  stroke: var(--bz-color-border);
  stroke-width: 1;
}

.trend-bars__bar--ink {
  fill: var(--bz-color-ink);
}

.trend-bars__bar--muted {
  fill: var(--bz-color-bg-chip);
  stroke: var(--bz-color-border);
  stroke-width: 1;
}

.trend-bars__label {
  fill: var(--bz-color-text-muted);
  font-size: 11px;
  font-family: var(--bz-font-mono);
}
</style>
