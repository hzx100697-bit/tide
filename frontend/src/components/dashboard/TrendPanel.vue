<script setup lang="ts">
import { computed } from 'vue'
import type { DashboardVO } from '@/api'

/**
 * 回顾面板（FR-40）。
 *
 * 【为什么把「趋势」和「最近记录」分开】
 * 最近记录回答「我昨天写了什么」，趋势回答「我这一段怎么样」。
 * 把两者揉在一起的结果是：用户要看趋势得往下滚过一堆卡片，
 * 而且很容易把某一天的极端值当成整体状态。
 *
 * 【曲线为什么只连有记录的点】
 * 后端只返回有记录的那些天，不补齐空白日期。补成 0 会让曲线在没记录的
 * 日子突然掉到底，看起来像情绪崩溃——而实际只是那天没写。
 * 缺口留空，本身就是一条信息：「这天我什么都没记」。
 */

const props = defineProps<{ data: DashboardVO }>()
const emit = defineEmits<{ (e: 'change-range', days: number): void }>()

const W = 660
const H = 180
const PAD_L = 26
const PAD_R = 10
const PAD_T = 12
const PAD_B = 22

const series = computed(() =>
  props.data.series.filter((p) => p.avgIntensity != null)
)

/** 曲线用当天强度均值（0~100）。没有强度的那天不进曲线，留空比压成 0 更诚实 */
function valueOf(p: DashboardVO['series'][number]) {
  return p.avgIntensity ?? null
}

const coords = computed(() => {
  const n = series.value.length
  const innerW = W - PAD_L - PAD_R
  const innerH = H - PAD_T - PAD_B
  return series.value.map((p, i) => {
    const v = valueOf(p) ?? 0
    return {
      ...p,
      v,
      x: n === 1 ? PAD_L + innerW / 2 : PAD_L + (innerW * i) / (n - 1),
      y: PAD_T + innerH - (innerH * Math.min(100, v)) / 100
    }
  })
})

const linePath = computed(() => {
  const c = coords.value
  if (c.length < 2) return ''
  return c.map((p, i) => `${i === 0 ? 'M' : 'L'}${p.x.toFixed(1)},${p.y.toFixed(1)}`).join(' ')
})

/** 面积：让曲线下面的空白也能传达「这段时间被记录了」 */
const areaPath = computed(() => {
  const c = coords.value
  if (c.length < 2) return ''
  const bottom = H - PAD_B
  return `${linePath.value} L${c[c.length - 1].x.toFixed(1)},${bottom} L${c[0].x.toFixed(1)},${bottom} Z`
})

const ranges = [7, 30, 90]

/** 情绪分布最多显示 6 条，多的合并成「其他」——条形超过 6 根就没有可读性了 */
const emotionSlices = computed(() => {
  const list = props.data.emotions ?? []
  if (list.length <= 6) return list
  const head = list.slice(0, 6)
  const restPercent = list.slice(6).reduce((s, e) => s + e.percent, 0)
  const restCount = list.slice(6).reduce((s, e) => s + e.count, 0)
  return [...head, { name: '其他', count: restCount, percent: restPercent }]
})
</script>

<template>
  <section class="panel">
    <header class="panel-head">
      <h2>这段时间</h2>
      <div class="ranges">
        <button
          v-for="r in ranges"
          :key="r"
          type="button"
          class="range"
          :class="{ on: data.days === r }"
          @click="emit('change-range', r)"
        >
          {{ r }} 天
        </button>
      </div>
    </header>

    <!-- 四个数字。没有数据时显示 0 是诚实的，但要在下面说明「还没有记录」 -->
    <div class="stats">
      <div class="stat">
        <span class="n">{{ data.streak }}</span>
        <span class="l">连续记录天数</span>
      </div>
      <div class="stat">
        <span class="n">{{ data.recordDays }}</span>
        <span class="l">记录过的天数</span>
      </div>
      <div class="stat">
        <span class="n">{{ data.thoughtCount }}</span>
        <span class="l">思维记录</span>
      </div>
      <div class="stat">
        <span class="n">{{ data.diaryCount }}</span>
        <span class="l">日记</span>
      </div>
    </div>

    <!-- 情绪强度曲线 -->
    <div class="block">
      <h3>心情强度</h3>
      <p v-if="!coords.length" class="hint">
        这段时间还没有记录。曲线要两条以上才有意义，先记几天再看。
      </p>
      <svg v-else :viewBox="`0 0 ${W} ${H}`" class="curve" role="img" aria-label="心情强度变化">
        <!-- 50 分参考线：中间那条，帮助判断「整体偏高还是偏低」 -->
        <line
          :x1="PAD_L"
          :x2="W - PAD_R"
          :y1="PAD_T + (H - PAD_T - PAD_B) / 2"
          :y2="PAD_T + (H - PAD_T - PAD_B) / 2"
          class="mid"
        />
        <path v-if="areaPath" :d="areaPath" class="area" />
        <path v-if="linePath" :d="linePath" class="line" />
        <g v-for="(p, i) in coords" :key="i">
          <circle :cx="p.x" :cy="p.y" r="3.5" class="dot" :fill="p.colorHex || 'var(--tide-primary)'" />
          <title>{{ p.date }} · {{ p.v }}{{ p.emotionName ? ' · ' + p.emotionName : '' }}</title>
        </g>
      </svg>
      <p class="axis-note">
        <span v-if="coords.length">{{ coords[0].date.slice(5) }}</span>
        <span v-if="coords.length > 1">{{ coords[coords.length - 1].date.slice(5) }}</span>
      </p>
    </div>

    <!-- 情绪分布 -->
    <div class="block">
      <h3>最常出现的情绪</h3>
      <p v-if="!emotionSlices.length" class="hint">还没有数据</p>
      <div v-else class="slices">
        <div v-for="e in emotionSlices" :key="e.name" class="slice">
          <span class="slice-name">{{ e.name }}</span>
          <span class="slice-track"><i :style="{ width: e.percent + '%' }" /></span>
          <span class="slice-val">{{ e.count }}</span>
        </div>
      </div>
    </div>

    <!-- 色彩带：把这段时间用过的颜色按时间排开，是「一眼看到这周是什么颜色」的部分 -->
    <div v-if="data.series.some((s) => s.colorHex)" class="block">
      <h3>这段时间的颜色</h3>
      <div class="ribbon">
        <span
          v-for="(p, i) in data.series.filter((s) => s.colorHex)"
          :key="i"
          class="ribbon-cell"
          :style="{ background: p.colorHex ?? 'transparent' }"
          :title="p.date"
        />
      </div>
    </div>

    <!-- 最近测评 -->
    <div class="block">
      <h3>最近测评</h3>
      <p v-if="!data.assessments.length" class="hint">
        还没做过测评。测评不是考试，只是把「最近怎么样」说得更具体一点。
      </p>
      <div v-else class="assess-list">
        <div v-for="a in data.assessments" :key="a.scaleCode" class="assess-row">
          <span class="a-name">{{ a.scaleName }}</span>
          <span class="a-level">{{ a.levelLabel }}</span>
          <span class="a-score">{{ a.totalScore }}</span>
          <span class="a-date">{{ a.date }}</span>
        </div>
      </div>
    </div>

    <!-- 待办行为激活 -->
    <div v-if="data.pendingActivities.length" class="block">
      <h3>计划里还没做的事</h3>
      <ul class="acts">
        <li v-for="a in data.pendingActivities" :key="a.id">
          {{ a.title }}
          <em v-if="a.planDate">{{ a.planDate }}</em>
        </li>
      </ul>
    </div>
  </section>
</template>

<style scoped>
.panel {
  padding: var(--tide-space-4);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-4);
}

.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--tide-space-3);
}

.panel-head h2 {
  margin: 0;
  font-size: var(--tide-font-base);
}

.ranges {
  display: flex;
  gap: 4px;
}

.range {
  padding: 3px 10px;
  border: 1px solid var(--tide-border);
  border-radius: 999px;
  background: transparent;
  cursor: pointer;
  font-size: 12px;
  color: var(--tide-text-muted);
}

.range.on {
  border-color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
  color: var(--tide-primary);
}

.stats {
  display: grid;
  grid-template-columns: repeat(4, 1fr);
  gap: var(--tide-space-2);
}

.stat {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: var(--tide-space-3);
  border-radius: var(--tide-radius-sm);
  background: color-mix(in srgb, var(--tide-border) 22%, transparent);
}

.stat .n {
  font-size: 22px;
  font-weight: 600;
  line-height: 1.1;
  font-variant-numeric: tabular-nums;
}

.stat .l {
  font-size: 12px;
  color: var(--tide-text-muted);
}

.block h3 {
  margin: 0 0 var(--tide-space-2);
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
  font-weight: 500;
}

.hint {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.curve {
  width: 100%;
  height: auto;
  display: block;
}

.mid {
  stroke: var(--tide-border);
  stroke-width: 1;
  stroke-dasharray: 4 4;
}

.area {
  fill: color-mix(in srgb, var(--tide-primary) 10%, transparent);
}

.line {
  fill: none;
  stroke: var(--tide-primary);
  stroke-width: 2;
  stroke-linejoin: round;
  stroke-linecap: round;
}

.dot {
  stroke: var(--tide-surface);
  stroke-width: 1.5;
}

.axis-note {
  display: flex;
  justify-content: space-between;
  margin: 4px 0 0;
  font-size: 11px;
  color: var(--tide-text-muted);
}

.slices {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.slice {
  display: grid;
  grid-template-columns: 72px 1fr 28px;
  align-items: center;
  gap: var(--tide-space-2);
  font-size: var(--tide-font-sm);
}

.slice-name {
  color: var(--tide-text-muted);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.slice-track {
  height: 6px;
  border-radius: 999px;
  background: var(--tide-border);
  overflow: hidden;
}

.slice-track i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: var(--tide-primary);
}

.slice-val {
  text-align: right;
  font-variant-numeric: tabular-nums;
  color: var(--tide-text-muted);
}

.ribbon {
  display: flex;
  height: 28px;
  border-radius: var(--tide-radius-sm);
  overflow: hidden;
}

.ribbon-cell {
  flex: 1;
  min-width: 6px;
}

.assess-list {
  display: flex;
  flex-direction: column;
}

.assess-row {
  display: grid;
  grid-template-columns: 1fr auto 40px 88px;
  align-items: center;
  gap: var(--tide-space-2);
  padding: 8px 0;
  border-bottom: 1px solid var(--tide-border);
  font-size: var(--tide-font-sm);
}

.assess-row:last-child {
  border-bottom: none;
}

.a-level {
  color: var(--tide-text-muted);
}

.a-score {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.a-date {
  text-align: right;
  font-size: 12px;
  color: var(--tide-text-muted);
}

.acts {
  margin: 0;
  padding-left: 18px;
  font-size: var(--tide-font-sm);
  line-height: 1.9;
}

.acts em {
  margin-left: 6px;
  font-style: normal;
  font-size: 12px;
  color: var(--tide-text-muted);
}
</style>
