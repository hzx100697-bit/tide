<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { insightApi } from '@/api'

/**
 * FR-35 个性化建议 + FR-33 徽章 + FR-41/42 周报/月报/心智周报。
 *
 * 三块放一页的理由：用户问「我最近怎么样」是一个问题，
 * 拆成三个页面会逼他分别去三个地方看同一件事。
 *
 * 建议由后端规则引擎生成（source=RULE），不是大模型编的——
 * 因此这里必须原样展示 disclaimer，「建议」不能包装成「诊断」。
 */

const loading = ref(false)
const tab = ref<'insight' | 'report' | 'badge'>('insight')

const days = ref(7)
const insight = ref<any>({ suggestions: [], metrics: {}, encouragement: '', disclaimer: '' })
const badges = ref<any>({ badges: [], streak: 0, maxStreak: 0, toNext: 0, nextMilestone: 0 })
const reportType = ref<'WEEKLY' | 'MONTHLY' | 'MIND_WEEKLY'>('WEEKLY')
const report = ref<any>(null)
const exporting = ref(false)

const METRIC_LABEL: Record<string, string> = {
  activeDays: '记录天数',
  avgMood: '平均心情',
  avgIntensity: '平均强度',
  volatility: '情绪波动',
  avgEfficiency: '睡眠效率',
  avgSleepMin: '平均睡眠',
  inBedWasteMin: '卧床未睡',
  thoughtCount: '思维记录',
  diaryCount: '日记篇数',
  usageMinutes: '使用时长',
  streak: '连续天数',
  bestDay: '最好的一天',
  worstDay: '最低的一天',
  assessmentDelta: '量表变化'
}

/** 单位不同，直接拼会得到「平均睡眠 412」这种读不懂的数 */
function metricUnit(k: string): string {
  if (k === 'avgSleepMin' || k === 'inBedWasteMin' || k === 'usageMinutes') return ' 分钟'
  if (k === 'avgEfficiency') return '%'
  if (k === 'activeDays' || k === 'thoughtCount' || k === 'diaryCount' ||
      k === 'streak') return ' 天'
  if (k === 'avgMood') return ' /10'
  if (k === 'avgIntensity' || k === 'volatility') return ' /100'
  return ''
}

function metricValue(k: string, val: any) {
  if (val === null || val === undefined) return '—'
  if (k === 'avgSleepMin' || k === 'inBedWasteMin' || k === 'usageMinutes') {
    const n = Number(val)
    return `${Math.floor(n / 60)} 小时 ${Math.round(n % 60)} 分`
  }
  return String(val)
}

/** 只展示有值的指标：一堆「—」会让报告看起来像坏了 */
const insightMetrics = computed(() => {
  const m = insight.value.metrics ?? {}
  return Object.keys(METRIC_LABEL)
    .filter((k) => m[k] !== null && m[k] !== undefined)
    .map((k) => ({ key: k, label: METRIC_LABEL[k], value: metricValue(k, m[k]), unit: metricUnit(k) }))
})

const reportMetrics = computed(() => {
  const m = report.value?.metrics ?? {}
  return Object.keys(METRIC_LABEL)
    .filter((k) => m[k] !== null && m[k] !== undefined)
    .map((k) => ({ key: k, label: METRIC_LABEL[k], value: metricValue(k, m[k]), unit: metricUnit(k) }))
})

const REPORT_TABS = [
  { key: 'WEEKLY', label: '周报' },
  { key: 'MONTHLY', label: '月报' },
  { key: 'MIND_WEEKLY', label: '心智色彩周报' }
] as const

async function loadInsight() {
  loading.value = true
  try {
    insight.value = await insightApi.insights(days.value)
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function loadBadges() {
  try {
    badges.value = await insightApi.badges()
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  }
}

async function loadReport() {
  loading.value = true
  try {
    report.value = await insightApi.report(reportType.value)
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

/**
 * 导出走 window.open 而不是 fetch：
 * 后端返回的是 text/html，浏览器直接渲染更符合「长图/打印」的用法，
 * 也能天然带上 Cookie——不过本项目用 Bearer 令牌，所以改为手动拼 URL 后带 token 打开。
 * 401 与 403 的差别在这里很重要：403 是「这个功能要会员」，应该明说。
 */
async function exportReport() {
  exporting.value = true
  try {
    const token = localStorage.getItem('tide_token') || sessionStorage.getItem('tide_token')
    const res = await fetch(
      `/api/v1/reports/${reportType.value}/export`,
      { headers: token ? { Authorization: `Bearer ${token}` } : {} }
    )
    if (res.status === 403) {
      ElMessage.warning('报告导出属于会员权益，查看报告本身不受影响')
      return
    }
    if (!res.ok) {
      ElMessage.error('导出失败，请稍后再试')
      return
    }
    const html = await res.text()
    const w = window.open('', '_blank')
    if (w) {
      w.document.write(html)
      w.document.close()
    } else {
      // 弹窗被拦截时退化为下载
      const blob = new Blob([html], { type: 'text/html;charset=utf-8' })
      const a = document.createElement('a')
      a.href = URL.createObjectURL(blob)
      a.download = `潮汐报告-${reportType.value}.html`
      a.click()
      URL.revokeObjectURL(a.href)
    }
  } finally {
    exporting.value = false
  }
}

function switchTab(t: typeof tab.value) {
  tab.value = t
  if (t === 'insight') loadInsight()
  else if (t === 'badge') loadBadges()
  else loadReport()
}

function pickReport(t: typeof reportType.value) {
  reportType.value = t
  loadReport()
}

onMounted(() => {
  loadInsight()
  loadBadges()
})
</script>

<template>
  <div class="page">
    <header class="head">
      <div>
        <h1>洞察与报告</h1>
        <p class="sub">基于你自己的记录统计得出，不和别人比</p>
      </div>
      <el-radio-group :model-value="tab" size="small" @update:model-value="switchTab($event as any)">
        <el-radio-button label="insight">建议</el-radio-button>
        <el-radio-button label="report">报告</el-radio-button>
        <el-radio-button label="badge">徽章</el-radio-button>
      </el-radio-group>
    </header>

    <!-- 建议 -->
    <template v-if="tab === 'insight'">
      <div class="row">
        <span class="row-label">时间窗</span>
        <el-radio-group :model-value="days" size="small" @update:model-value="(v: any) => { days = v; loadInsight() }">
          <el-radio-button :label="7">近 7 天</el-radio-button>
          <el-radio-button :label="30">近 30 天</el-radio-button>
        </el-radio-group>
      </div>

      <section v-loading="loading" class="card">
        <div v-if="insight.encouragement" class="encourage">{{ insight.encouragement }}</div>
        <ul class="suggestions">
          <li v-for="(s, i) in insight.suggestions ?? []" :key="i">{{ s }}</li>
        </ul>
        <div v-if="insightMetrics.length" class="metrics">
          <div v-for="m in insightMetrics" :key="m.key" class="metric">
            <b>{{ m.value }}</b>
            <span>{{ m.label }}</span>
          </div>
        </div>
        <p v-if="insight.disclaimer" class="disclaimer">{{ insight.disclaimer }}</p>
      </section>
    </template>

    <!-- 报告 -->
    <template v-else-if="tab === 'report'">
      <div class="row">
        <el-radio-group
          :model-value="reportType"
          size="small"
          @update:model-value="(v: any) => pickReport(v)"
        >
          <el-radio-button v-for="r in REPORT_TABS" :key="r.key" :label="r.key">
            {{ r.label }}
          </el-radio-button>
        </el-radio-group>
        <el-button size="small" :loading="exporting" @click="exportReport">导出 / 打印</el-button>
      </div>

      <section v-loading="loading" class="card report">
        <template v-if="report">
          <div class="report-head">
            <h2>{{ REPORT_TABS.find((r) => r.key === reportType)?.label }}</h2>
            <span class="period">{{ report.from }} ~ {{ report.to }}</span>
          </div>

          <div v-if="report.mainColor" class="color-band">
            <span class="swatch" :style="{ background: report.mainColor }" />
            <div>
              <b>{{ report.mainColorName || '主色调' }}</b>
              <p>这段时间出现最多的颜色</p>
            </div>
          </div>

          <div class="metrics">
            <div v-for="m in reportMetrics" :key="m.key" class="metric">
              <b>{{ m.value }}</b>
              <span>{{ m.label }}</span>
            </div>
          </div>

          <div v-if="report.topEmotions?.length" class="block">
            <h3>高频情绪</h3>
            <div class="chips">
              <span v-for="e in report.topEmotions" :key="e.word ?? e.emotion" class="chip">
                {{ e.word ?? e.emotion }}<i v-if="e.cnt != null">{{ e.cnt }}</i>
              </span>
            </div>
          </div>

          <div v-if="report.highDistortions?.length" class="block">
            <h3>反复出现的思维偏差</h3>
            <div class="chips">
              <span v-for="d in report.highDistortions" :key="d.code ?? d.name" class="chip warn">
                {{ d.name ?? d.code }}<i v-if="d.cnt != null">{{ d.cnt }}</i>
              </span>
            </div>
          </div>

          <div v-if="report.comment" class="comment">{{ report.comment }}</div>
          <p v-if="report.disclaimer" class="disclaimer">{{ report.disclaimer }}</p>
        </template>
        <div v-else class="empty">这段时间还没有足够的数据生成报告。</div>
      </section>
    </template>

    <!-- 徽章 -->
    <template v-else>
      <section class="card">
        <div class="streak">
          <div class="streak-main">
            <b>{{ badges.streak ?? 0 }}</b>
            <span>当前连续天数</span>
          </div>
          <div class="streak-side">
            <div>最长 {{ badges.maxStreak ?? 0 }} 天</div>
            <div v-if="badges.toNext">距下一个里程碑还差 {{ badges.toNext }} 天</div>
          </div>
        </div>
        <el-progress
          v-if="badges.nextMilestone"
          :percentage="Math.min(100, Math.round(((badges.streak ?? 0) / badges.nextMilestone) * 100))"
          :show-text="false"
          :stroke-width="6"
        />
        <div class="badges">
          <div
            v-for="b in badges.badges ?? []"
            :key="b.days"
            class="badge"
            :class="{ achieved: b.achieved }"
          >
            <span class="medal">{{ b.achieved ? '🏅' : '⚪' }}</span>
            <b>{{ b.name ?? b.days + ' 天' }}</b>
            <span class="badge-days">{{ b.days }} 天</span>
          </div>
        </div>
        <p v-if="badges.notice" class="disclaimer">{{ badges.notice }}</p>
      </section>
    </template>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 14px; }
.head { display: flex; justify-content: space-between; align-items: flex-end; gap: 12px; flex-wrap: wrap; }
h1 { font-size: 20px; margin: 0; color: var(--tide-text); }
.sub { margin: 4px 0 0; color: var(--tide-text-muted); font-size: var(--tide-font-sm); }
.row { display: flex; align-items: center; gap: 12px; flex-wrap: wrap; }
.row-label { font-size: 12px; color: var(--tide-text-muted); }

.card { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 14px; padding: 16px; }
.encourage { font-size: 15px; color: var(--tide-primary); font-weight: 600; margin-bottom: 10px; }
.suggestions { margin: 0; padding-left: 18px; display: flex; flex-direction: column; gap: 8px; }
.suggestions li { font-size: 13px; line-height: 1.75; color: var(--tide-text); }

.metrics { display: grid; grid-template-columns: repeat(auto-fill, minmax(110px, 1fr)); gap: 10px; margin-top: 14px; }
.metric { background: color-mix(in srgb, var(--tide-primary) 5%, transparent);
  border-radius: 10px; padding: 10px; text-align: center; }
.metric b { display: block; font-size: 15px; color: var(--tide-text); }
.metric span { font-size: 11px; color: var(--tide-text-muted); }

.disclaimer { margin: 14px 0 0; font-size: 11px; color: var(--tide-text-muted); line-height: 1.6; }

.report-head { display: flex; justify-content: space-between; align-items: baseline; }
.report-head h2 { margin: 0; font-size: 16px; color: var(--tide-text); }
.period { font-size: 12px; color: var(--tide-text-muted); }

.color-band { display: flex; align-items: center; gap: 12px; margin-top: 14px;
  padding: 12px; border-radius: 12px; border: 1px solid var(--tide-border); }
.swatch { width: 40px; height: 40px; border-radius: 10px; flex: none; }
.color-band b { font-size: 14px; color: var(--tide-text); }
.color-band p { margin: 2px 0 0; font-size: 11px; color: var(--tide-text-muted); }

.block { margin-top: 16px; }
.block h3 { font-size: 13px; margin: 0 0 8px; color: var(--tide-text); }
.chips { display: flex; gap: 8px; flex-wrap: wrap; }
.chip { font-size: 12px; padding: 4px 10px; border-radius: 999px;
  background: color-mix(in srgb, var(--tide-primary) 10%, transparent); color: var(--tide-text); }
.chip.warn { background: color-mix(in srgb, var(--tide-warn) 16%, transparent); }
.chip i { font-style: normal; margin-left: 6px; color: var(--tide-text-muted); }

.comment { margin-top: 16px; font-size: 13px; line-height: 1.85; color: var(--tide-text);
  padding: 12px; border-left: 3px solid var(--tide-accent); background: color-mix(in srgb, var(--tide-accent) 6%, transparent); }
.empty { font-size: 13px; color: var(--tide-text-muted); padding: 20px 0; }

.streak { display: flex; justify-content: space-between; align-items: center; margin-bottom: 14px; }
.streak-main b { font-size: 34px; color: var(--tide-primary); }
.streak-main span { display: block; font-size: 11px; color: var(--tide-text-muted); }
.streak-side { text-align: right; font-size: 12px; color: var(--tide-text-muted); line-height: 1.9; }

.badges { display: grid; grid-template-columns: repeat(auto-fill, minmax(96px, 1fr)); gap: 10px; margin-top: 16px; }
.badge { display: flex; flex-direction: column; align-items: center; gap: 2px;
  padding: 12px 6px; border-radius: 12px; border: 1px dashed var(--tide-border); opacity: .55; }
.badge.achieved { opacity: 1; border-style: solid; border-color: color-mix(in srgb, var(--tide-accent) 45%, transparent);
  background: color-mix(in srgb, var(--tide-accent) 8%, transparent); }
.medal { font-size: 20px; }
.badge b { font-size: 12px; color: var(--tide-text); }
.badge-days { font-size: 10px; color: var(--tide-text-muted); }
</style>
