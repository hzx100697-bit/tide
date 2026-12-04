<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { calendarApi } from '@/api'

/**
 * FR-11 日历视图 + FR-12 纪念日 + FR-18 聚合展示。
 *
 * 关键实现点：日期字符串一律用本地时区拼（y-m-d），
 * 不用 toISOString().slice(0,10) —— 东八区 00:00~08:00 会被算成前一天，
 * 表现为「今天记的心情出现在昨天格子里」。
 *
 * 空白日不填灰底色：把「没记录」渲染成灰色，用户会读成「那天不好」，
 * 而事实上只是没打开应用。记录工具不应制造负罪感。
 */

const loading = ref(false)
const year = ref(new Date().getFullYear())
const month = ref(new Date().getMonth() + 1)
const granularity = ref<'MONTH' | 'YEAR'>('MONTH')
const data = ref<any>({ days: [], summary: {}, countdown: {} })
const dayData = ref<Record<string, any>>({})
const yearData = ref<any>({ months: [] })

const dialog = ref(false)
const editing = ref<any>(null)
const form = ref<any>({
  title: '',
  eventDate: fmt(new Date()),
  repeatYearly: true,
  icon: '🎂',
  bgColor: '#E8A87C',
  note: ''
})
const ICONS = ['🎂', '💗', '🎁', '⭐', '✈️', '🎓', '🏠', '🐾', '🌊', '🌙', '🍀', '🎉']

function fmt(d: Date) {
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

const todayStr = fmt(new Date())

/** 月历前置空白：周一为一周起点 */
const leadingBlanks = computed(() => {
  const first = new Date(year.value, month.value - 1, 1)
  const dow = (first.getDay() + 6) % 7
  return Array.from({ length: dow }, () => null)
})

const cells = computed(() => [...leadingBlanks.value, ...(data.value.days ?? [])])
const monthTitle = computed(() => `${year.value} 年 ${month.value} 月`)
const countdown = computed(() => data.value.countdown ?? {})

async function load() {
  loading.value = true
  try {
    if (granularity.value === 'YEAR') {
      yearData.value = await calendarApi.get(year.value, undefined, 'YEAR')
      return
    }
    data.value = await calendarApi.get(year.value, month.value, 'MONTH')
    const map: Record<string, any> = {}
    for (const d of data.value.days ?? []) map[d.date] = d
    dayData.value = map
  } catch {
    // 请求层已提示
  } finally {
    loading.value = false
  }
}

function shift(delta: number) {
  if (granularity.value === 'YEAR') {
    year.value += delta
  } else {
    let m = month.value + delta
    let y = year.value
    if (m < 1) {
      m = 12
      y--
    } else if (m > 12) {
      m = 1
      y++
    }
    month.value = m
    year.value = y
  }
  load()
}

function goToday() {
  const now = new Date()
  year.value = now.getFullYear()
  month.value = now.getMonth() + 1
  load()
}

watch(granularity, load)

function openCreate(date?: string) {
  editing.value = null
  form.value = {
    title: '',
    eventDate: date ?? fmt(new Date()),
    repeatYearly: true,
    icon: '🎂',
    bgColor: '#E8A87C',
    note: ''
  }
  dialog.value = true
}

function openEdit(ev: any) {
  editing.value = ev
  form.value = { ...ev }
  dialog.value = true
}

async function save() {
  if (!form.value.title?.trim()) {
    ElMessage.warning('请填写标题')
    return
  }
  try {
    if (editing.value) await calendarApi.update(editing.value.id, form.value)
    else await calendarApi.create(form.value)
    ElMessage.success('已保存')
    dialog.value = false
    load()
  } catch {
    /* 已提示 */
  }
}

async function removeEvent(ev: any) {
  try {
    await ElMessageBox.confirm(`删除「${ev.title}」？`, '确认', { type: 'warning' })
  } catch {
    return
  }
  await calendarApi.remove(ev.id)
  ElMessage.success('已删除')
  dialog.value = false
  load()
}

/** 点空白日直接新建纪念日；有记录的日子留给详情页处理 */
function openDay(d: any) {
  const cell = dayData.value[d.date]
  if (!cell) return
  if (!cell.moodHex && !cell.hasDiary && !cell.hasThought && !cell.hasAssessment) {
    openCreate(d.date)
  }
}

onMounted(load)
</script>

<template>
  <div class="page" v-loading="loading">
    <header class="head">
      <div>
        <h1>日历</h1>
        <p class="sub">颜色是当天的情绪主色，角标是记录类型与纪念日</p>
      </div>
      <div class="actions">
        <el-radio-group v-model="granularity" size="small">
          <el-radio-button label="MONTH">月</el-radio-button>
          <el-radio-button label="YEAR">年</el-radio-button>
        </el-radio-group>
        <el-button size="small" @click="goToday">今天</el-button>
        <el-button type="primary" size="small" @click="openCreate()">标记纪念日</el-button>
      </div>
    </header>

    <div v-if="countdown.next || countdown.last" class="countdown">
      <div v-if="countdown.next" class="cd-item">
        <span class="cd-icon">⏳</span>
        <span>距离「{{ countdown.next.title }}」还有</span>
        <b>{{ countdown.next.days }}</b>
        <span>天</span>
      </div>
      <div v-if="countdown.last" class="cd-item last">
        <span class="cd-icon">🕯</span>
        <span>「{{ countdown.last.title }}」已过</span>
        <b>{{ countdown.last.days }}</b>
        <span>天</span>
      </div>
    </div>

    <div class="nav">
      <el-button text @click="shift(-1)">‹</el-button>
      <span class="title">{{ monthTitle }}</span>
      <el-button text @click="shift(1)">›</el-button>
    </div>

    <template v-if="granularity === 'MONTH'">
      <div class="week-head">
        <span v-for="w in ['一', '二', '三', '四', '五', '六', '日']" :key="w">{{ w }}</span>
      </div>
      <div class="grid">
        <div
          v-for="(d, i) in cells"
          :key="i"
          class="cell"
          :class="{ empty: !d, today: d?.date === todayStr }"
          @click="d && openDay(d)"
        >
          <template v-if="d">
            <div class="cell-top">
              <span class="num">{{ Number(d.date.slice(8)) }}</span>
              <span class="marks">
                <i v-if="d.hasDiary" title="有日记">📖</i>
                <i v-if="d.hasThought" title="有思维记录">✍️</i>
                <i v-if="d.hasAssessment" title="有测评">📊</i>
              </span>
            </div>
            <div class="swatch" :style="{ background: d.moodHex || 'transparent' }"
                 :class="{ none: !d.moodHex }">
              <span v-if="d.moodName" class="swatch-name">{{ d.moodName }}</span>
            </div>
            <div v-if="d.words?.length" class="words">
              <span v-for="w in d.words.slice(0, 2)" :key="w">{{ w }}</span>
            </div>
            <div v-if="d.sleepEfficiency" class="eff">睡眠 {{ d.sleepEfficiency }}%</div>
            <div v-if="d.events?.length" class="evs">
              <span
                v-for="e in d.events"
                :key="e.id"
                class="ev"
                :style="{ background: e.color || 'var(--tide-primary)' }"
                :title="e.title"
                @click.stop="openEdit(e)"
              >{{ e.icon || '📌' }}</span>
            </div>
          </template>
        </div>
      </div>

      <div class="summary">
        <div class="stat">
          <b>{{ data.summary?.recordDays ?? 0 }}</b>
          <span>本月记录天数</span>
        </div>
        <div class="stat">
          <b>{{ data.summary?.avgMood ?? '—' }}</b>
          <span>平均心情</span>
        </div>
        <div class="stat">
          <b>{{ data.summary?.streak ?? 0 }}</b>
          <span>连续记录</span>
        </div>
        <div class="stat">
          <b>{{ data.summary?.bestDay?.date?.slice(5) ?? '—' }}</b>
          <span>最好的一天</span>
        </div>
        <div class="stat">
          <b>{{ data.summary?.worstDay?.date?.slice(5) ?? '—' }}</b>
          <span>最难的一天</span>
        </div>
      </div>
    </template>

    <div v-else class="year-grid">
      <div
        v-for="m in yearData.months"
        :key="m.month"
        class="ym"
        :style="{ opacity: m.recordDays ? 1 : 0.45 }"
        @click="month = m.month; granularity = 'MONTH'"
      >
        <div class="ym-title">{{ m.month }} 月</div>
        <div class="ym-bar"><i :style="{ width: Math.min(100, m.recordDays * 3.4) + '%' }" /></div>
        <div class="ym-meta">{{ m.recordDays }} 天 · {{ m.avgMood ?? '—' }}</div>
      </div>
    </div>

    <el-dialog v-model="dialog" :title="editing ? '编辑纪念日' : '标记纪念日'" width="460px">
      <el-form label-width="76px">
        <el-form-item label="标题">
          <el-input v-model="form.title" maxlength="20" placeholder="如：恋爱纪念日" />
        </el-form-item>
        <el-form-item label="日期">
          <el-date-picker v-model="form.eventDate" type="date" value-format="YYYY-MM-DD" />
        </el-form-item>
        <el-form-item label="图标">
          <div class="icons">
            <span
              v-for="ic in ICONS"
              :key="ic"
              class="icon-pick"
              :class="{ on: form.icon === ic }"
              @click="form.icon = ic"
            >{{ ic }}</span>
          </div>
        </el-form-item>
        <el-form-item label="底色"><el-color-picker v-model="form.bgColor" /></el-form-item>
        <el-form-item label="每年重复">
          <el-switch v-model="form.repeatYearly" />
          <span class="hint">2 月 29 日的纪念日在平年按 2 月 28 日计算</span>
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.note" type="textarea" :rows="2" maxlength="200" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button v-if="editing" type="danger" text @click="removeEvent(editing)">删除</el-button>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.head { display: flex; justify-content: space-between; align-items: flex-end; gap: 12px; flex-wrap: wrap; }
h1 { font-size: 20px; margin: 0; color: var(--tide-text); }
.sub { margin: 4px 0 0; color: var(--tide-text-muted); font-size: var(--tide-font-sm); }
.actions { display: flex; gap: 8px; align-items: center; flex-wrap: wrap; }

.countdown { display: flex; gap: 10px; flex-wrap: wrap; }
.cd-item {
  display: flex; align-items: center; gap: 6px; padding: 8px 14px;
  border-radius: 999px; font-size: 13px; color: var(--tide-text);
  background: var(--tide-surface); border: 1px solid var(--tide-border);
}
.cd-item b { color: var(--tide-primary); font-size: 16px; }
.cd-item.last b { color: var(--tide-text-muted); }

.nav { display: flex; align-items: center; justify-content: center; gap: 12px; }
.title { font-weight: 600; color: var(--tide-text); }

.week-head { display: grid; grid-template-columns: repeat(7, 1fr); text-align: center;
  font-size: 12px; color: var(--tide-text-muted); }

.grid { display: grid; grid-template-columns: repeat(7, 1fr); gap: 8px; }
.cell {
  min-height: 96px; border: 1px solid var(--tide-border); border-radius: 12px;
  background: var(--tide-surface); padding: 8px; cursor: pointer; position: relative;
  transition: border-color .2s, transform .2s;
}
.cell:hover { border-color: var(--tide-primary); transform: translateY(-1px); }
.cell.empty { background: transparent; border-style: dashed; cursor: default; }
.cell.today { box-shadow: 0 0 0 2px color-mix(in srgb, var(--tide-primary) 35%, transparent); }
.cell-top { display: flex; justify-content: space-between; align-items: center; }
.num { font-size: 13px; color: var(--tide-text); }
.marks { font-size: 10px; letter-spacing: -2px; }
.swatch { margin-top: 6px; height: 28px; border-radius: 8px; display: flex;
  align-items: center; justify-content: center; }
.swatch.none { border: 1px dashed var(--tide-border); }
.swatch-name { font-size: 10px; color: #fff; text-shadow: 0 1px 2px rgba(0,0,0,.35); }
.words { display: flex; gap: 4px; flex-wrap: wrap; margin-top: 4px; }
.words span { font-size: 10px; color: var(--tide-text-muted); }
.eff { font-size: 10px; color: var(--tide-text-muted); margin-top: 2px; }
.evs { position: absolute; right: 6px; bottom: 6px; display: flex; gap: 3px; }
.ev { font-size: 12px; width: 18px; height: 18px; border-radius: 50%; display: grid; place-items: center; }

.summary { display: grid; grid-template-columns: repeat(5, 1fr); gap: 10px; }
.stat { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 12px; padding: 12px; text-align: center; }
.stat b { display: block; font-size: 18px; color: var(--tide-primary); }
.stat span { font-size: 11px; color: var(--tide-text-muted); }

.year-grid { display: grid; grid-template-columns: repeat(4, 1fr); gap: 10px; }
.ym { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 12px; padding: 12px; cursor: pointer; }
.ym-title { font-size: 13px; color: var(--tide-text); }
.ym-bar { height: 6px; border-radius: 3px; background: var(--tide-border); margin: 8px 0; }
.ym-bar i { display: block; height: 6px; border-radius: 3px; background: var(--tide-primary); }
.ym-meta { font-size: 11px; color: var(--tide-text-muted); }

.icons { display: flex; gap: 6px; flex-wrap: wrap; }
.icon-pick { width: 30px; height: 30px; display: grid; place-items: center;
  border-radius: 8px; cursor: pointer; border: 1px solid transparent; }
.icon-pick.on { border-color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 10%, transparent); }
.hint { margin-left: 8px; font-size: 11px; color: var(--tide-text-muted); }

@media (max-width: 760px) {
  .cell { min-height: 72px; padding: 5px; }
  .summary { grid-template-columns: repeat(2, 1fr); }
  .year-grid { grid-template-columns: repeat(2, 1fr); }
}
</style>
