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
  /*
    同一天可能有多条记录（FR-09 允许早/中/晚各一条），而日历一格只能显示一个。
    取「强度最大的那条」作为代表，而不是「最后一条」：
    一天的基调通常由最强烈的那个感受决定，晚上随手记的「还行」不该盖掉
    早上那场很重的焦虑。强度相同时保留先到的（列表按日期倒序、id 倒序，
    即当天最新的一条），保证渲染稳定、不会因刷新顺序变化而跳动。
  */
  records.value.forEach((r) => {
    const prev = m.get(r.recordDate)
    if (!prev || r.intensity > prev.intensity) {
      m.set(r.recordDate, r)
    }
  })
  return m
})

/** 当天共有几条记录，用于格子里显示一个小小的「+N」 */
const countByDate = computed(() => {
  const m = new Map<string, number>()
  records.value.forEach((r) => m.set(r.recordDate, (m.get(r.recordDate) ?? 0) + 1))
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

  const days = inMonth.length
  // 强度均值：替代原来的分数均值。分数已由大类折算而来，是派生值，
  // 而强度才是用户真实填的东西，用它概括「这个月有多用力」更诚实。
  const avgIntensity = Math.round(
    inMonth.reduce((a, c) => a + c.record!.intensity, 0) / days
  )

  // 出现最多的大类，作为「本月最常出现的情绪」
  const freq = new Map<string, number>()
  inMonth.forEach((c) => {
    const k = c.record!.emotionName || '未分类'
    freq.set(k, (freq.get(k) ?? 0) + 1)
  })
  let topName = ''
  let topCount = 0
  freq.forEach((n, k) => {
    if (n > topCount) {
      topCount = n
      topName = k
    }
  })

  return { days, avgIntensity, topName, topCount }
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

/**
 * 格子着色。按情绪大类分三档，而不是按分数分档。
 *
 * <p>这里刻意不做「越绿越好」的渐变：颜色只用来区分情绪方向，
 * 不是评分。用户不该从日历上读出「这个月我不及格」。
 */
function cellClass(c: { inMonth: boolean; isToday: boolean; record: MoodRecordVO | null }) {
  const name = c.record?.emotionName || ''
  return {
    dim: !c.inMonth,
    today: c.isToday,
    'has-record': !!c.record,
    good: name === '愉快' || name === '平静',
    mid: name === '疲惫',
    low: ['低落', '烦躁', '焦虑', '愤怒', '羞耻'].includes(name)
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
          <template v-if="c.record">
            <span class="emotion-name">{{ c.record.emotionName || '—' }}</span>
            <!-- 当天有多条时给个提示，避免用户以为只剩一条 -->
            <span v-if="(countByDate.get(c.key) ?? 0) > 1" class="more">
              +{{ (countByDate.get(c.key) ?? 1) - 1 }}
            </span>
          </template>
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
          <span class="num">{{ summary.avgIntensity }}</span>
          <span class="label">平均强度</span>
        </div>
        <div class="stat">
          <span class="num">{{ summary.topName || '—' }}</span>
          <span class="label">出现最多（{{ summary.topCount }} 天）</span>
        </div>
      </div>
      <p class="disclaimer">
        这些数字只用于回顾，不构成任何评估或诊断。情绪有起伏是常态，
        平均强度高不等于状态差，记录天数少也不代表没在努力。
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

/*
  格子里显示情绪名而不是数字。
  数字需要用户记住「几分代表什么」，而「焦虑」两个字直接可读；
  代价是字号必须小，所以限制宽度并允许省略，避免把 2×3 的格子撑变形。
*/
.emotion-name {
  max-width: 100%;
  padding: 0 4px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 11px;
  font-weight: 600;
  color: var(--tide-text);
}

/* 同日多条时的小角标 */
.more {
  position: absolute;
  top: 2px;
  right: 4px;
  font-size: 10px;
  color: var(--tide-text-muted);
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
