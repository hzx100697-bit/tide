<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { recordApi, type MoodRecordVO } from '@/api'

/**
 * 日历视图（FR-09）。
 *
 * 关键决定：空白日不参与任何着色，也不显示「未记录」的提示文案。
 * 若把空白渲染成灰色，用户会把「没记录」读成「那天不好」，
 * 而事实上只是没打开应用。记录工具不应制造负罪感，这会让用户彻底放弃记录。
 *
 * 因此本页只有两种状态：有记录（按分数着色）、无记录（留白，无任何标记）。
 */

const router = useRouter()

const records = ref<MoodRecordVO[]>([])
const loading = ref(false)
const cursor = ref(new Date())

/** 以 userId 无关的本地日期为准，避免 UTC 偏移把凌晨记录算到前一天 */
function keyOf(d: Date) {
  const y = d.getFullYear()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${y}-${m}-${day}`
}

const byDate = computed(() => {
  const m = new Map<string, MoodRecordVO>()
  // 同一天只保留最后一条，日历格子只显示一个数字
  records.value.forEach((r) => m.set(r.recordDate, r))
  return m
})

const monthLabel = computed(() =>
  `${cursor.value.getFullYear()} 年 ${cursor.value.getMonth() + 1} 月`
)

/**
 * 生成 6×7 网格。固定 42 格，行数不随月份变化，
 * 避免切换月份时页面高度跳动。
 */
const cells = computed(() => {
  const y = cursor.value.getFullYear()
  const m = cursor.value.getMonth()
  const first = new Date(y, m, 1)
  // getDay(): 0=周日。要按周一起始，把 0 映射为 6
  const lead = (first.getDay() + 6) % 7
  const start = new Date(y, m, 1 - lead)

  return Array.from({ length: 42 }, (_, i) => {
    const d = new Date(start.getFullYear(), start.getMonth(), start.getDate() + i)
    const key = keyOf(d)
    return {
      key,
      day: d.getDate(),
      inMonth: d.getMonth() === m,
      isToday: key === keyOf(new Date()),
      record: byDate.value.get(key) ?? null
    }
  })
})

const summary = computed(() => {
  const inMonth = cells.value.filter((c) => c.inMonth && c.record)
  if (!inMonth.length) return null
  const scores = inMonth.map((c) => c.record!.moodScore)
  const avg = scores.reduce((a, b) => a + b, 0) / scores.length
  return {
    days: inMonth.length,
    avg: avg.toFixed(1),
    high: Math.max(...scores),
    low: Math.min(...scores)
  }
})

function prevMonth() {
  cursor.value = new Date(cursor.value.getFullYear(), cursor.value.getMonth() - 1, 1)
}

function nextMonth() {
  cursor.value = new Date(cursor.value.getFullYear(), cursor.value.getMonth() + 1, 1)
}

function goToday() {
  cursor.value = new Date()
}

function cellClass(c: { inMonth: boolean; isToday: boolean; record: MoodRecordVO | null }) {
  return {
    dim: !c.inMonth,
    today: c.isToday,
    'has-record': !!c.record,
    good: !!c.record && c.record.moodScore >= 7,
    mid: !!c.record && c.record.moodScore >= 4 && c.record.moodScore < 7,
    low: !!c.record && c.record.moodScore < 4
  }
}

function goRecord() {
  router.push({ name: 'record' })
}

async function load() {
  loading.value = true
  try {
    // 骨架阶段一次取 200 条覆盖约半年；正式实现应按月区间查询
    const r = await recordApi.list(1, 200)
    records.value = r.items
  } catch {
    records.value = []
  } finally {
    loading.value = false
  }
}

onMounted(load)
</script>

<template>
  <div class="calendar">
    <header class="head">
      <h1>日历</h1>
      <p class="sub">
        只有你记录过的日子才会被着色。<strong>空白只代表那天没有记录</strong>，不代表那天过得不好。
      </p>
    </header>

    <div class="toolbar">
      <div class="nav">
        <el-button size="small" @click="prevMonth">上个月</el-button>
        <span class="month">{{ monthLabel }}</span>
        <el-button size="small" @click="nextMonth">下个月</el-button>
        <el-button size="small" text type="primary" @click="goToday">回到今天</el-button>
      </div>
      <el-button size="small" type="primary" plain @click="goRecord">写今天的记录</el-button>
    </div>

    <section v-loading="loading" class="grid-wrap">
      <div class="weekdays">
        <span v-for="w in ['一', '二', '三', '四', '五', '六', '日']" :key="w">{{ w }}</span>
      </div>
      <div class="grid">
        <div v-for="c in cells" :key="c.key" class="cell" :class="cellClass(c)">
          <span class="day">{{ c.day }}</span>
          <span v-if="c.record" class="score">{{ c.record.moodScore }}</span>
        </div>
      </div>
    </section>

    <section v-if="summary" class="summary">
      <h2>本月概览</h2>
      <div class="stats">
        <div class="stat">
          <span class="num">{{ summary.days }}</span>
          <span class="label">天有记录</span>
        </div>
        <div class="stat">
          <span class="num">{{ summary.avg }}</span>
          <span class="label">平均分数</span>
        </div>
        <div class="stat">
          <span class="num">{{ summary.high }}</span>
          <span class="label">最高</span>
        </div>
        <div class="stat">
          <span class="num">{{ summary.low }}</span>
          <span class="label">最低</span>
        </div>
      </div>
      <p class="disclaimer">
        这些数字只用于回顾，不构成任何评估或诊断。情绪有起伏是常态，
        平均分低不等于状态差，记录天数少也不代表没在努力。
      </p>
    </section>

    <section v-else class="no-data">
      <p>本月还没有足够的数据来汇总。</p>
      <p class="sub">继续记录几天，这里会出现概览。</p>
    </section>
  </div>
</template>

<style scoped>
.calendar {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-4);
  max-width: 820px;
}

.head h1 {
  margin: 0 0 6px;
  font-size: var(--tide-font-xl);
}

.head .sub {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.head .sub strong {
  color: var(--tide-primary);
}

.toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--tide-space-3);
  flex-wrap: wrap;
}

.nav {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
}

.month {
  min-width: 120px;
  text-align: center;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.grid-wrap {
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.weekdays {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 6px;
  margin-bottom: 6px;
}

.weekdays span {
  padding: 4px 0;
  text-align: center;
  font-size: 12px;
  color: var(--tide-text-muted);
}

.grid {
  display: grid;
  grid-template-columns: repeat(7, 1fr);
  gap: 6px;
}

.cell {
  position: relative;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 2px;
  aspect-ratio: 1 / 1;
  border: 1px solid transparent;
  border-radius: var(--tide-radius-sm);
  /* 无记录：完全留白，不加底色、不加虚线，避免暗示「缺失」 */
  background: transparent;
}

.cell.dim {
  opacity: 0.3;
}

.cell.today {
  border-color: var(--tide-primary);
}

.cell.good {
  background: color-mix(in srgb, var(--tide-success) 14%, transparent);
}

.cell.mid {
  background: color-mix(in srgb, var(--tide-warn) 14%, transparent);
}

.cell.low {
  background: color-mix(in srgb, var(--tide-danger) 14%, transparent);
}

.day {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
  font-variant-numeric: tabular-nums;
}

.score {
  font-size: var(--tide-font-sm);
  font-weight: 600;
  color: var(--tide-text);
  font-variant-numeric: tabular-nums;
}

.summary h2 {
  margin: 0 0 var(--tide-space-2);
  font-size: var(--tide-font-lg);
}

.stats {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(110px, 1fr));
  gap: var(--tide-space-2);
}

.stat {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 2px;
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.num {
  font-size: var(--tide-font-lg);
  font-weight: 600;
  color: var(--tide-primary);
  font-variant-numeric: tabular-nums;
}

.label {
  font-size: 12px;
  color: var(--tide-text-muted);
}

.disclaimer {
  margin: var(--tide-space-3) 0 0;
  padding: var(--tide-space-3);
  border-left: 3px solid var(--tide-accent);
  border-radius: 0 var(--tide-radius-sm) var(--tide-radius-sm) 0;
  font-size: 12px;
  line-height: 1.8;
  color: var(--tide-text-muted);
  background: color-mix(in srgb, var(--tide-accent) 7%, transparent);
}

.no-data {
  padding: var(--tide-space-4);
  text-align: center;
  border: 1px dashed var(--tide-border);
  border-radius: var(--tide-radius);
}

.no-data p {
  margin: 0 0 4px;
}

.no-data .sub {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}
</style>
