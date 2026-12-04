<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { checkinApi, sleepApi } from '@/api'

/**
 * FR-15 睡眠日志 + FR-16 睡眠效率 + FR-17 快速打卡。
 *
 * 表单收「上床 / 入睡 / 醒来」三个时刻，不在前端算时长：
 * 派生逻辑只允许有一份（后端），否则前端一套、报告一套，两边迟早对不上。
 */

const loading = ref(false)
const saving = ref(false)
const data = ref<any>({ items: [], avgEfficiency: null })
const result = ref<any>(null)

const today = new Date()
const dateStr = (d: Date) => {
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}

const form = reactive({
  sleepDate: dateStr(today),
  bedTime: '23:00',
  sleepTime: '23:30',
  wakeTime: '07:00',
  awakenCount: 1,
  awakenMin: 15,
  quality: 3,
  note: ''
})

/** 补记只允许最近 7 天：更早的回忆不可靠，补了反而污染趋势 */
const minDate = dateStr(new Date(today.getTime() - 6 * 86400_000))

const quickScore = ref(5)
const checkins = ref<any[]>([])
const quickNote = ref('')

const levelText: Record<string, string> = {
  NORMAL: '正常',
  MILD: '轻度不足',
  POOR: '明显不足'
}

const levelColor = computed(() => {
  const e = result.value?.efficiency ?? data.value.avgEfficiency
  if (e == null) return 'var(--tide-text-muted)'
  if (e >= 85) return 'var(--tide-success)'
  return e >= 75 ? 'var(--tide-warn)' : 'var(--tide-danger)'
})

async function load() {
  loading.value = true
  try {
    data.value = await sleepApi.list(30)
    checkins.value = await checkinApi.list(14)
  } catch {
    /* 已提示 */
  } finally {
    loading.value = false
  }
}

async function save() {
  saving.value = true
  try {
    result.value = await sleepApi.save({ ...form })
    ElMessage.success('已保存，派生指标已按公式重算')
    await load()
  } catch {
    /* 已提示 */
  } finally {
    saving.value = false
  }
}

async function quickCheckin() {
  await checkinApi.create(quickScore.value, quickNote.value || undefined)
  ElMessage.success('打卡完成')
  quickNote.value = ''
  checkins.value = await checkinApi.list(14)
}

onMounted(load)
</script>

<template>
  <div class="page" v-loading="loading">
    <header>
      <h1>睡眠</h1>
      <p class="sub">睡眠效率 = 实际睡眠时长 ÷ 卧床时长 × 100%。低于 85% 说明卧床时间偏长。</p>
    </header>

    <div class="cols">
      <section class="card">
        <h2>记一晚</h2>
        <el-form label-position="top" size="default">
          <div class="row2">
            <el-form-item label="日期">
              <el-date-picker
                v-model="form.sleepDate"
                type="date"
                value-format="YYYY-MM-DD"
                :disabled-date="(d: Date) => d < new Date(minDate) || d > new Date()"
              />
            </el-form-item>
            <el-form-item label="主观质量（1~5）">
              <el-rate v-model="form.quality" :max="5" />
            </el-form-item>
          </div>
          <div class="row3">
            <el-form-item label="上床">
              <el-time-select v-model="form.bedTime" start="20:00" step="00:05" end="03:00" />
            </el-form-item>
            <el-form-item label="入睡">
              <el-time-select v-model="form.sleepTime" start="20:00" step="00:05" end="04:00" />
            </el-form-item>
            <el-form-item label="醒来">
              <el-time-select v-model="form.wakeTime" start="04:00" step="00:05" end="12:00" />
            </el-form-item>
          </div>
          <div class="row2">
            <el-form-item label="夜醒次数">
              <el-input-number v-model="form.awakenCount" :min="0" :max="20" />
            </el-form-item>
            <el-form-item label="夜间清醒总分钟">
              <el-input-number v-model="form.awakenMin" :min="0" :max="600" :step="5" />
            </el-form-item>
          </div>
          <el-form-item label="备注">
            <el-input v-model="form.note" maxlength="200" placeholder="睡前做了什么、有没有做梦" />
          </el-form-item>
          <el-button type="primary" :loading="saving" @click="save">保存并计算</el-button>
        </el-form>

        <div v-if="result" class="result">
          <div class="big" :style="{ color: levelColor }">
            {{ result.efficiency }}%
            <span class="lv">{{ levelText[result.level] }}</span>
          </div>
          <div class="meta">
            卧床 {{ result.inBedMin }} 分钟 · 实际睡眠 {{ result.actualSleepMin }} 分钟 ·
            入睡用了 {{ result.latencyMin }} 分钟
          </div>
          <div v-if="result.advice" class="advice">{{ result.advice }}</div>
        </div>
      </section>

      <section class="card">
        <h2>快速打卡</h2>
        <p class="tip">5 秒记一次，不写完整表单。打卡只补充趋势，不覆盖当天的主记录。</p>
        <div class="quick">
          <span class="qv">{{ quickScore }}</span>
          <el-slider v-model="quickScore" :min="1" :max="10" :show-tooltip="false" />
        </div>
        <el-input v-model="quickNote" maxlength="30" placeholder="一句话（可选）" />
        <el-button type="primary" style="margin-top: 10px" @click="quickCheckin">打卡</el-button>

        <div class="checkins" v-if="checkins.length">
          <div v-for="c in checkins" :key="c.d" class="ck">
            <span>{{ c.d.slice(5) }}</span>
            <div class="bar"><i :style="{ width: (c.score ?? 0) * 10 + '%' }" /></div>
            <b>{{ c.score }}</b>
          </div>
        </div>
      </section>
    </div>

    <section class="card">
      <div class="head-row">
        <h2>最近 30 天</h2>
        <span v-if="data.avgEfficiency" class="avg" :style="{ color: levelColor }">
          平均 {{ data.avgEfficiency }}%
        </span>
      </div>

      <el-alert
        v-if="data.lowStreak14"
        type="warning"
        :closable="false"
        show-icon
        :title="data.advice"
        style="margin-bottom: 12px"
      />

      <div v-if="!data.items?.length" class="empty">
        还没有睡眠记录。今晚睡前记一次，明早就能看到效率。
      </div>
      <div v-else class="list">
        <div v-for="s in data.items" :key="s.sleep_date" class="item">
          <span class="d">{{ s.sleep_date }}</span>
          <div class="track">
            <div class="fill" :style="{ width: Math.min(100, s.efficiency ?? 0) + '%' }" />
          </div>
          <span class="e">{{ s.efficiency ?? '—' }}%</span>
          <span class="q">{{ '★'.repeat(s.quality ?? 0) }}</span>
          <span class="dur">{{ Math.round((s.duration_min ?? 0) / 60 * 10) / 10 }}h</span>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
h1 { font-size: 20px; margin: 0; color: var(--tide-text); }
h2 { font-size: 15px; margin: 0 0 12px; color: var(--tide-text); }
.sub { margin: 4px 0 0; color: var(--tide-text-muted); font-size: var(--tide-font-sm); }
.cols { display: grid; grid-template-columns: 1.3fr 1fr; gap: 16px; }
.card { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 14px; padding: 18px; }
.row2 { display: grid; grid-template-columns: 1fr 1fr; gap: 10px; }
.row3 { display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px; }
.result { margin-top: 16px; padding: 14px; border-radius: 12px;
  background: color-mix(in srgb, var(--tide-primary) 6%, transparent); }
.big { font-size: 28px; font-weight: 700; }
.lv { font-size: 12px; margin-left: 6px; font-weight: 400; }
.meta { font-size: 12px; color: var(--tide-text-muted); margin-top: 4px; }
.advice { font-size: 12px; color: var(--tide-warn); margin-top: 8px; line-height: 1.7; }

.tip { font-size: 12px; color: var(--tide-text-muted); margin: 0 0 10px; line-height: 1.7; }
.quick { display: flex; align-items: center; gap: 12px; margin-bottom: 10px; }
.qv { font-size: 26px; font-weight: 700; color: var(--tide-primary); width: 44px; }
.checkins { margin-top: 14px; display: flex; flex-direction: column; gap: 6px; }
.ck { display: flex; align-items: center; gap: 8px; font-size: 12px; color: var(--tide-text-muted); }
.bar { flex: 1; height: 6px; border-radius: 3px; background: var(--tide-border); }
.bar i { display: block; height: 6px; border-radius: 3px; background: var(--tide-primary); }

.head-row { display: flex; justify-content: space-between; align-items: baseline; }
.avg { font-size: 13px; font-weight: 600; }
.list { display: flex; flex-direction: column; gap: 8px; }
.item { display: grid; grid-template-columns: 92px 1fr 52px 76px 44px;
  align-items: center; gap: 10px; font-size: 12px; color: var(--tide-text-muted); }
.track { height: 8px; border-radius: 4px; background: var(--tide-border); overflow: hidden; }
.fill { height: 8px; border-radius: 4px;
  background: linear-gradient(90deg, var(--tide-primary), var(--tide-accent)); }
.empty { color: var(--tide-text-muted); font-size: 13px; padding: 20px 0; text-align: center; }
.q { color: var(--tide-warn); }

@media (max-width: 820px) {
  .cols { grid-template-columns: 1fr; }
  .item { grid-template-columns: 76px 1fr 48px; }
  .q, .dur { display: none; }
}
</style>
