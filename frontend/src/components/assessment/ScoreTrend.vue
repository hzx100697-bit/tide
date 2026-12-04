<script setup lang="ts">
import { computed } from 'vue'

/**
 * 得分趋势折线（FR-32）。
 *
 * 【为什么自己画 SVG 而不是引图表库】
 * 这个图只需要「一条折线 + 一条分级参考线 + 几个点」。
 * 引一个图表库要几十 KB，还要处理它自己的主题适配，
 * 而这里的横轴是日期、纵轴是量表总分，刻度由后端分级规则给出——
 * 用通用图表库反而要额外把分级色带「翻译」成它的配置格式。
 *
 * 【分级色带怎么画】
 * 需求书写的是「得分随时间 + 分级色带 + 相邻两次对比」。
 * 色带按每次测评的 levelCode 给点着色，而不是整条线渐变：
 * 点代表一次真实测评，只有点上知道它当时属于哪一级；
 * 线只是连接，不该凭空承担分级语义。
 */

const props = defineProps<{
  points: { date: string; score: number; levelCode?: string }[]
  /** 纵轴上限，不传则按数据最大值向上取整 */
  max?: number
}>()

const W = 640
const H = 200
const PAD_L = 34
const PAD_R = 12
const PAD_T = 14
const PAD_B = 26

/** 只有 1 个点时画不出线，但仍要把那个点画出来 */
const real = computed(() => props.points.filter((p) => p.score != null))

const upper = computed(() => {
  if (props.max) return props.max
  const m = Math.max(...real.value.map((p) => p.score), 1)
  // 向上取整到 5 的倍数，避免纵轴出现 17.3 这种刻度
  return Math.ceil(m / 5) * 5
})

const coords = computed(() => {
  const n = real.value.length
  const innerW = W - PAD_L - PAD_R
  const innerH = H - PAD_T - PAD_B
  return real.value.map((p, i) => ({
    ...p,
    x: n === 1 ? PAD_L + innerW / 2 : PAD_L + (innerW * i) / (n - 1),
    y: PAD_T + innerH - (innerH * Math.min(p.score, upper.value)) / upper.value
  }))
})

const linePath = computed(() => {
  const c = coords.value
  if (c.length === 0) return ''
  if (c.length === 1) return ''
  return c.map((p, i) => `${i === 0 ? 'M' : 'L'}${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' ')
})

/** 分级 → 颜色。用严重度语义，不用色相环，避免「重度」被画成明亮的颜色 */
function colorOf(level?: string) {
  switch ((level ?? '').toUpperCase()) {
    case 'SEVERE':
    case 'MOD_SEVERE':
    case 'POOR':
      return 'var(--tide-danger)'
    case 'MODERATE':
      return 'var(--tide-warn)'
    case 'MILD':
      return 'var(--tide-info)'
    case 'NONE':
    case 'GOOD':
      return 'var(--tide-success)'
    default:
      return 'var(--tide-primary)'
  }
}

/** 纵轴刻度：0 / 中 / 满 */
const ticks = computed(() => {
  const u = upper.value
  return [0, Math.round(u / 2), u]
})
</script>

<template>
  <div class="trend">
    <p v-if="!real.length" class="empty">还没有数据</p>
    <svg v-else :viewBox="`0 0 ${W} ${H}`" class="canvas" role="img" aria-label="得分趋势">
      <!-- 横向网格与纵轴刻度 -->
      <g>
        <template v-for="t in ticks" :key="t">
          <line
            :x1="PAD_L"
            :x2="W - PAD_R"
            :y1="PAD_T + (H - PAD_T - PAD_B) * (1 - t / upper)"
            :y2="PAD_T + (H - PAD_T - PAD_B) * (1 - t / upper)"
            class="grid"
          />
          <text
            :x="PAD_L - 6"
            :y="PAD_T + (H - PAD_T - PAD_B) * (1 - t / upper) + 4"
            class="tick"
            text-anchor="end"
          >
            {{ t }}
          </text>
        </template>
      </g>

      <path v-if="linePath" :d="linePath" class="line" />

      <g v-for="(p, i) in coords" :key="i">
        <circle :cx="p.x" :cy="p.y" r="4" :fill="colorOf(p.levelCode)" class="dot" />
        <title>{{ p.date }} · {{ p.score }} 分</title>
      </g>

      <!-- 日期只标首尾，中间挤在一起反而看不清 -->
      <text v-if="coords.length" :x="coords[0].x" :y="H - 8" class="tick" text-anchor="start">
        {{ coords[0].date.slice(5) }}
      </text>
      <text
        v-if="coords.length > 1"
        :x="coords[coords.length - 1].x"
        :y="H - 8"
        class="tick"
        text-anchor="end"
      >
        {{ coords[coords.length - 1].date.slice(5) }}
      </text>
    </svg>
  </div>
</template>

<style scoped>
.trend {
  width: 100%;
}

.canvas {
  width: 100%;
  height: auto;
  display: block;
}

.grid {
  stroke: var(--tide-border);
  stroke-width: 1;
  stroke-dasharray: 3 3;
}

.tick {
  fill: var(--tide-text-muted);
  font-size: 11px;
}

.line {
  fill: none;
  stroke: var(--tide-primary);
  stroke-width: 2;
  stroke-linejoin: round;
  stroke-linecap: round;
  opacity: 0.7;
}

.dot {
  stroke: var(--tide-surface);
  stroke-width: 1.5;
}

.empty {
  margin: 0;
  padding: var(--tide-space-4);
  text-align: center;
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}
</style>
