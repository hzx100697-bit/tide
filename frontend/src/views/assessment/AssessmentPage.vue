<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { ArrowLeft, Timer, Document } from '@element-plus/icons-vue'
import { assessmentApi, type ScaleSummary, type ScaleDetail, type AssessmentResult } from '@/api'
import ScoreTrend from '@/components/assessment/ScoreTrend.vue'

/**
 * 心理测评（FR-24 ~ FR-32）。
 *
 * 【这个页面最容易做错的地方，以及为什么这样处理】
 *
 * 1 **结果不能是「结论」**
 *   需求书 FR-31 明令禁止「你患有 XX 症」这类表述。所以结果页第一屏给的是
 *   「得分 / 分级 / 这个分级的意思」，不是「你有中度抑郁」。
 *   免责声明不是页脚小字，是正文的一块——它本来就该被读到。
 *
 * 2 **风险项不能被总分掩盖**
 *   PHQ-9 第 9 题（自伤念头）单独标记为 riskFlag。一个人总分 8 分但第 9 题
 *   答了「几乎每天」，风险高于总分 16 分但第 9 题答「完全没有」的人。
 *   所以风险块放在总分上方，而不是按总分排序决定要不要显示。
 *
 * 3 **答到一半必须能走**
 *   人格类量表几十题，没人能一口气答完。每次作答都自动暂存，
 *   下次进来直接续答——这是 FR-26「进度可保存」的落地。
 *
 * 4 **同量表 7 天内重测要提示**
 *   不是禁止，是提示「间隔过短，参考意义有限」（FR-32）。
 *   禁止会让用户以为系统在拦他，提示才是把判断权交回去。
 */

type View = 'list' | 'quiz' | 'result' | 'history'

const view = ref<View>('list')
const loading = ref(false)
const submitting = ref(false)

const scales = ref<ScaleSummary[]>([])
const detail = ref<ScaleDetail | null>(null)
const assessmentId = ref<number | null>(null)
const answers = ref<Record<number, number>>({})
const result = ref<AssessmentResult | null>(null)

/** 分步作答：每步题数。PSQI 19 题、MBTI 28 题、霍兰德 60 题，按 5 题一步分 */
const STEP = 5
const stepIndex = ref(0)

/** 历史页 */
const historyScale = ref<string>('')
const historyList = ref<AssessmentResult[]>([])
const trendPoints = ref<{ date: string; score: number; levelCode?: string }[]>([])

const answeredCount = computed(() => Object.keys(answers.value).length)
const totalCount = computed(() => detail.value?.itemCount ?? 0)
const progress = computed(() =>
  totalCount.value === 0 ? 0 : Math.round((answeredCount.value / totalCount.value) * 100)
)
const allAnswered = computed(() => totalCount.value > 0 && answeredCount.value >= totalCount.value)

/** 当前这一步要显示的题 */
const stepQuestions = computed(() => {
  const qs = detail.value?.questions ?? []
  const start = stepIndex.value * STEP
  return qs.slice(start, start + STEP)
})

const stepTotal = computed(() => Math.ceil((detail.value?.questions.length ?? 0) / STEP))
const isLastStep = computed(() => stepIndex.value >= stepTotal.value - 1)

/**
 * 按分类分组。
 *
 * 心理健康类与人格职业类必须分开——前者评估「最近的状态」，会随时间变；
 * 后者描述「长期的倾向」，不建议频繁重测。混在一排卡片里，
 * 用户会以为它们是同一类东西，然后每天去测一次 MBTI。
 */
const grouped = computed(() => {
  const mental = scales.value.filter((s) => s.category === 'MENTAL')
  const other = scales.value.filter((s) => s.category !== 'MENTAL')
  const groups: { key: string; label: string; note: string; items: ScaleSummary[] }[] = []
  if (mental.length) {
    groups.push({
      key: 'MENTAL',
      label: '情绪与睡眠',
      note: '评估最近一段时间的状态。结果会随时间变化，建议间隔两周以上再测。',
      items: mental
    })
  }
  if (other.length) {
    groups.push({
      key: 'OTHER',
      label: '自我探索',
      note: '了解自己的倾向，不是给人分类。结果不具临床意义，也不该用来做招聘或升学判断。',
      items: other
    })
  }
  return groups
})

async function loadScales() {
  loading.value = true
  try {
    scales.value = await assessmentApi.scales()
  } finally {
    loading.value = false
  }
}

/**
 * 打开量表。
 *
 * `start` 本身是「有草稿返回草稿、没有才新建」，所以续答与新建走同一条路径——
 * 前端不需要先问一句「我有没有草稿」，也就不会出现「问了没草稿、点开始时
 * 恰好又生成了草稿」这种两次请求之间的竞态。
 */
async function openScale(code: string) {
  loading.value = true
  try {
    const d = await assessmentApi.scale(code)
    detail.value = d
    stepIndex.value = 0

    if (d.intervalWarning) {
      ElMessage.warning(d.intervalWarning)
    }

    const a = await assessmentApi.start(code)
    assessmentId.value = a.id

    // 后端返回的 answers 键在 JSON 里是字符串，统一成 number 才和题号对得上
    const restored: Record<number, number> = {}
    Object.entries(a.answers ?? {}).forEach(([k, v]) => {
      restored[Number(k)] = Number(v)
    })
    answers.value = restored

    if (Object.keys(restored).length > 0) {
      // 直接跳到第一个未答的题所在的步，省得用户从第 1 题往下翻
      const firstUnanswered = d.questions.find((q) => restored[q.no] == null)
      stepIndex.value = firstUnanswered
        ? Math.floor(d.questions.indexOf(firstUnanswered) / STEP)
        : 0
      ElMessage.info('接着上次的进度继续')
    }

    view.value = 'quiz'
    window.scrollTo({ top: 0 })
  } finally {
    loading.value = false
  }
}

/** 暂存：作答变化后防抖保存，用户随手关掉页面也不丢 */
let saveTimer: ReturnType<typeof setTimeout> | null = null

function scheduleSave() {
  if (saveTimer) clearTimeout(saveTimer)
  saveTimer = setTimeout(async () => {
    if (!assessmentId.value) return
    try {
      await assessmentApi.saveAnswers(assessmentId.value, answers.value)
    } catch {
      // 拦截器已提示。暂存失败不该打断作答——答完交卷时会整体再存一次
    }
  }, 800)
}

function choose(no: number, value: number) {
  answers.value = { ...answers.value, [no]: value }
  scheduleSave()
}

function nextStep() {
  const unanswered = stepQuestions.value.filter((q) => answers.value[q.no] == null)
  if (unanswered.length) {
    ElMessage.warning(`这一步还有 ${unanswered.length} 题没选，答完再往下`)
    return
  }
  if (!isLastStep.value) {
    stepIndex.value++
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }
}

function prevStep() {
  if (stepIndex.value > 0) {
    stepIndex.value--
    window.scrollTo({ top: 0, behavior: 'smooth' })
  }
}

async function submit() {
  if (!allAnswered.value) {
    ElMessage.warning(`还有 ${totalCount.value - answeredCount.value} 题没答完`)
    return
  }
  if (!assessmentId.value) return
  submitting.value = true
  try {
    // 交卷前先把最后一次改动落库，避免「答完最后一步立刻点交卷」时后端缺答案
    await assessmentApi.saveAnswers(assessmentId.value, answers.value)
    result.value = await assessmentApi.submit(assessmentId.value)
    view.value = 'result'
    window.scrollTo({ top: 0, behavior: 'smooth' })
  } finally {
    submitting.value = false
  }
}

async function openHistory(scaleCode?: string) {
  view.value = 'history'
  const code = scaleCode ?? historyScale.value ?? scales.value[0]?.code ?? ''
  if (code !== historyScale.value) {
    historyScale.value = code
    await loadHistory()
  } else {
    await loadHistory()
  }
}

async function loadHistory() {
  if (!historyScale.value) return
  loading.value = true
  try {
    const [list, trend] = await Promise.all([
      assessmentApi.history(historyScale.value, 30),
      assessmentApi.trend(historyScale.value, 30)
    ])
    historyList.value = list
    trendPoints.value = trend
  } finally {
    loading.value = false
  }
}

watch(historyScale, () => {
  if (view.value === 'history') loadHistory()
})

/**
 * 结果页的分项条。
 *
 * 不同量表 detail 结构不同（成分 / 兴趣 / 特质），在这里统一成「名称 + 数值 + 上限」，
 * 模板只认这一种形状——否则模板里会堆满按 type 分支的 v-if。
 */
const bars = computed(() => {
  const d = (result.value?.detail ?? {}) as Record<string, unknown>
  const type = String(d.type ?? '')
  if (type === 'COMPONENT') {
    const comps = (d.components ?? []) as { name?: string; score?: number; max?: number }[]
    return comps.map((c) => ({ name: c.name ?? '', value: c.score ?? 0, max: c.max ?? 3 }))
  }
  if (type === 'HOLLAND' || type === 'TRAIT') {
    const scores = (d.scores ?? []) as { name?: string; score?: number; max?: number }[]
    return scores.map((s) => ({ name: s.name ?? '', value: s.score ?? 0, max: s.max ?? 50 }))
  }
  return []
})

/** MBTI 四维：画两极占比而不是数值——MBTI 没有「总分」这回事 */
const dimensionBars = computed(() => {
  const d = (result.value?.detail ?? {}) as Record<string, unknown>
  if (String(d.type ?? '') !== 'DIMENSION') return []
  return (d.bars ?? []) as {
    dim: string
    chosen: string
    tie: boolean
    poles: { pole: string; count: number; percent: number }[]
  }[]
})

const mbtiTie = computed(() => {
  const d = (result.value?.detail ?? {}) as Record<string, unknown>
  return Boolean(d.tie)
})

/**
 * 与上次对比。
 *
 * null 时返回空串而不是「持平」——「没测过」和「没变化」是两件事，
 * 写成持平会让用户以为自己上次也测了。
 */
const deltaText = computed(() => {
  const r = result.value
  if (!r || r.scoreDelta == null) return ''
  if (r.scoreDelta === 0) return '与上次相同'
  return r.scoreDelta > 0 ? `比上次高 ${r.scoreDelta} 分` : `比上次低 ${Math.abs(r.scoreDelta)} 分`
})

function shortDate(iso: string) {
  return (iso ?? '').slice(0, 10)
}

function backToList() {
  view.value = 'list'
  detail.value = null
  result.value = null
  assessmentId.value = null
  answers.value = {}
  loadScales()
}

onMounted(loadScales)
onBeforeUnmount(() => {
  if (saveTimer) clearTimeout(saveTimer)
})
</script>

<template>
  <div class="assess">
    <!-- ============ 量表列表 ============ -->
    <template v-if="view === 'list'">
      <header class="head">
        <div>
          <h1>心理测评</h1>
          <p class="sub">
            这些量表帮你把「最近怎么样」说得更具体一点。
            <strong>它们不是诊断工具</strong>，结果不能替代专业评估。
          </p>
        </div>
        <el-button text @click="openHistory()">历史与趋势</el-button>
      </header>

      <section v-for="g in grouped" :key="g.key" class="group">
        <div class="group-head">
          <h2>{{ g.label }}</h2>
          <p class="group-note">{{ g.note }}</p>
        </div>
        <div class="cards">
          <article v-for="s in g.items" :key="s.code" class="card">
            <div class="card-top">
              <h3>{{ s.name }}</h3>
              <span class="cat">{{ s.categoryLabel }}</span>
            </div>
            <p class="desc">{{ s.description }}</p>
            <div class="meta">
              <span><el-icon><Document /></el-icon> {{ s.itemCount }} 题</span>
              <span><el-icon><Timer /></el-icon> 约 {{ s.estimatedMinutes }} 分钟</span>
            </div>
            <div class="card-actions">
              <el-button type="primary" size="small" :loading="loading" @click="openScale(s.code)">
                开始
              </el-button>
              <el-button size="small" text @click="openHistory(s.code)">看历史</el-button>
            </div>
          </article>
        </div>
      </section>

      <p v-if="!loading && !scales.length" class="empty">没有可用的量表</p>
    </template>

    <!-- ============ 答题 ============ -->
    <template v-else-if="view === 'quiz' && detail">
      <header class="quiz-head">
        <button class="back" type="button" @click="backToList">
          <el-icon><ArrowLeft /></el-icon> 返回
        </button>
        <div class="quiz-title">
          <h1>{{ detail.name }}</h1>
          <span class="quiz-count">{{ answeredCount }}/{{ totalCount }} 题</span>
        </div>
        <div class="bar"><i :style="{ width: progress + '%' }" /></div>
        <p class="quiz-note">
          没有对错，按最近两周的真实情况选。答到一半可以退出，进度会留着。
        </p>
      </header>

      <p v-if="detail.intervalWarning" class="interval">{{ detail.intervalWarning }}</p>

      <section class="questions">
        <div v-for="q in stepQuestions" :key="q.no" class="q">
          <p class="q-text">
            <span class="q-no">{{ q.no }}</span>
            {{ q.text }}
          </p>
          <div class="opts">
            <button
              v-for="(o, i) in q.options"
              :key="i"
              type="button"
              class="opt"
              :class="{ on: answers[q.no] === i }"
              @click="choose(q.no, i)"
            >
              {{ o.text }}
            </button>
          </div>
        </div>
      </section>

      <footer class="quiz-foot">
        <el-button :disabled="stepIndex === 0" @click="prevStep">上一步</el-button>
        <span class="step-label">{{ stepIndex + 1 }} / {{ stepTotal }}</span>
        <el-button v-if="!isLastStep" type="primary" @click="nextStep">下一步</el-button>
        <el-button
          v-else
          type="primary"
          :loading="submitting"
          :disabled="!allAnswered"
          @click="submit"
        >
          交卷看结果
        </el-button>
      </footer>
    </template>

    <!-- ============ 结果 ============ -->
    <template v-else-if="view === 'result' && result">
      <header class="head">
        <div>
          <h1>{{ result.scaleName }}</h1>
          <p class="sub">{{ shortDate(result.createdAt) }}</p>
        </div>
        <el-button text @click="backToList">返回列表</el-button>
      </header>

      <!-- 风险项放在总分上方：总分高但没风险、与总分不高但有风险，后者更需要被看见 -->
      <section v-if="result.riskFlag" class="risk">
        <h2>有一题需要单独说一下</h2>
        <p>
          你在「想伤害自己」这一题上不是「完全没有」。这句话本身不代表什么，
          但它值得被认真对待——请尽快联系一个你信任的人，或者拨打
          <strong>全国统一心理援助热线 12356</strong>。如果此刻有具体的计划，
          或手边有能伤到自己的东西，请先把它交给别人保管。
        </p>
      </section>

      <section class="score-card">
        <div class="score-main">
          <span class="score-num">{{ result.totalScore }}</span>
          <span v-if="result.category === 'MENTAL'" class="score-unit">分</span>
        </div>
        <div class="score-side">
          <span class="level">{{ result.levelLabel }}</span>
          <span v-if="deltaText" class="delta">{{ deltaText }}</span>
        </div>
      </section>

      <!-- 分项：心理健康类的成分条 / 职业类的兴趣条 / 人格类的特质条 -->
      <section v-if="bars.length" class="panel">
        <h2>分项</h2>
        <div class="bar-list">
          <div v-for="b in bars" :key="b.name" class="bar-row">
            <span class="bar-name">{{ b.name }}</span>
            <span class="bar-track">
              <i :style="{ width: Math.min(100, (b.value / (b.max || 1)) * 100) + '%' }" />
            </span>
            <span class="bar-val">{{ b.value }}</span>
          </div>
        </div>
      </section>

      <section v-if="dimensionBars.length" class="panel">
        <h2>四个维度</h2>
        <p v-if="mbtiTie" class="tie-note">
          其中至少一个维度两极票数相同，取的是前一个字母。这说明你两边都有，
          不必把它当成「定论」。
        </p>
        <div class="dims">
          <div v-for="d in dimensionBars" :key="d.dim" class="dim">
            <div class="dim-labels">
              <span v-for="p in d.poles" :key="p.pole" :class="{ win: p.pole === d.chosen }">
                {{ p.pole }} {{ p.percent }}%
              </span>
            </div>
            <div class="dim-track">
              <i
                v-for="p in d.poles"
                :key="p.pole"
                :style="{ width: p.percent + '%' }"
                :class="{ win: p.pole === d.chosen }"
              />
            </div>
          </div>
        </div>
      </section>

      <section class="panel">
        <h2>这个分数是什么意思</h2>
        <p class="prose">{{ result.meaning }}</p>
        <p class="prose">{{ result.levelExplanation }}</p>
      </section>

      <section v-if="result.nextActions?.length" class="panel">
        <h2>接下来可以做点什么</h2>
        <ul class="actions-list">
          <li v-for="(a, i) in result.nextActions" :key="i">{{ a }}</li>
        </ul>
      </section>

      <section class="panel muted">
        <h2>这个量表的局限</h2>
        <p class="prose">{{ result.limitation }}</p>
      </section>

      <section v-if="result.minorNotice" class="panel minor">
        <p class="prose">{{ result.minorNotice }}</p>
      </section>

      <!-- 免责声明是正文的一块，不是页脚小字 -->
      <section class="disclaimer">
        <h2>请先读这段</h2>
        <p>{{ result.disclaimer }}</p>
        <p>
          这些量表不是诊断工具，结果会受到你做题时的状态影响。
          分数高不代表「你有病」，分数低也不代表「你没问题」。
          如果它让你更担心了，去找专业的人聊一次，比反复重测有用。
        </p>
      </section>

      <div class="result-actions">
        <el-button @click="openHistory(result.scaleCode)">看这个量表的历史</el-button>
        <el-button type="primary" @click="openScale(result.scaleCode)">重测一次</el-button>
      </div>
    </template>

    <!-- ============ 历史与趋势 ============ -->
    <template v-else-if="view === 'history'">
      <header class="head">
        <div>
          <h1>历史与趋势</h1>
          <p class="sub">
            同一个量表的变化才有可比性。不同量表的分数量纲不同，不能放在一起看。
          </p>
        </div>
        <el-button text @click="backToList">返回列表</el-button>
      </header>

      <div class="picker">
        <el-select v-model="historyScale" placeholder="选一个量表">
          <el-option v-for="s in scales" :key="s.code" :label="s.name" :value="s.code" />
        </el-select>
      </div>

      <section class="panel">
        <h2>得分变化</h2>
        <ScoreTrend :points="trendPoints" />
        <p class="trend-note">
          点的颜色是当次的分级。只有点有分级含义，连线只是把两次测评连起来。
        </p>
      </section>

      <section class="panel">
        <h2>每次测评</h2>
        <p v-if="!historyList.length" class="empty">这个量表还没有记录</p>
        <div v-else class="hist-list">
          <div v-for="h in historyList" :key="h.assessmentId" class="hist-row">
            <span class="hist-date">{{ shortDate(h.createdAt) }}</span>
            <span class="hist-score">{{ h.totalScore }}</span>
            <span class="hist-level">{{ h.levelLabel }}</span>
            <span v-if="h.riskFlag" class="hist-risk">风险项</span>
          </div>
        </div>
      </section>
    </template>
  </div>
</template>

<style scoped>
.assess {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-4);
  max-width: 920px;
}

/* ---------- 通用头 ---------- */
.head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--tide-space-3);
}

.head h1 {
  margin: 0 0 6px;
  font-size: var(--tide-font-xl);
}

.sub {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.7;
  color: var(--tide-text-muted);
}

/* ---------- 列表 ---------- */
.group {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-3);
}

.group-head h2 {
  margin: 0 0 4px;
  font-size: var(--tide-font-lg);
}

.group-note {
  margin: 0;
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
  line-height: 1.7;
}

.cards {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
  gap: var(--tide-space-3);
}

.card {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
  padding: var(--tide-space-4);
  background: var(--tide-surface);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
}

.card-top {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--tide-space-2);
}

.card-top h3 {
  margin: 0;
  font-size: var(--tide-font-base);
}

.cat {
  flex: none;
  padding: 1px 8px;
  font-size: 11px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
  color: var(--tide-primary);
}

.desc {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.7;
  color: var(--tide-text-muted);
  flex: 1;
}

.meta {
  display: flex;
  gap: var(--tide-space-3);
  font-size: 12px;
  color: var(--tide-text-muted);
}

.meta span {
  display: inline-flex;
  align-items: center;
  gap: 3px;
}

.card-actions {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
}

/* ---------- 答题 ---------- */
.quiz-head {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
}

.back {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  align-self: flex-start;
  padding: 0;
  border: none;
  background: none;
  cursor: pointer;
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.quiz-title {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: var(--tide-space-3);
}

.quiz-title h1 {
  margin: 0;
  font-size: var(--tide-font-xl);
}

.quiz-count {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
  font-variant-numeric: tabular-nums;
}

.bar {
  display: block;
  height: 6px;
  border-radius: 999px;
  background: var(--tide-border);
  overflow: hidden;
}

.bar i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: var(--tide-primary);
  transition: width 0.25s ease;
}

.quiz-note {
  margin: 0;
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.interval {
  margin: 0;
  padding: var(--tide-space-3);
  border-radius: var(--tide-radius-sm);
  background: color-mix(in srgb, var(--tide-warn) 12%, transparent);
  font-size: var(--tide-font-sm);
  line-height: 1.7;
}

.questions {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-4);
}

.q {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
  padding: var(--tide-space-4);
  background: var(--tide-surface);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
}

.q-text {
  display: flex;
  gap: var(--tide-space-2);
  margin: 0;
  font-size: var(--tide-font-base);
  line-height: 1.7;
}

.q-no {
  flex: none;
  width: 22px;
  height: 22px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: 50%;
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
  color: var(--tide-primary);
  font-size: 12px;
}

.opts {
  display: flex;
  flex-wrap: wrap;
  gap: var(--tide-space-2);
}

.opt {
  padding: 8px 14px;
  border: 1px solid var(--tide-border);
  border-radius: 999px;
  background: transparent;
  cursor: pointer;
  font-size: var(--tide-font-sm);
  color: var(--tide-text);
  transition: all 0.15s ease;
}

.opt:hover {
  border-color: color-mix(in srgb, var(--tide-primary) 50%, transparent);
}

.opt.on {
  border-color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
  color: var(--tide-primary);
}

.quiz-foot {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--tide-space-3);
  padding: var(--tide-space-3) 0;
}

.step-label {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
  font-variant-numeric: tabular-nums;
}

/* ---------- 结果 ---------- */
.risk {
  padding: var(--tide-space-4);
  border-radius: var(--tide-radius);
  border: 1px solid color-mix(in srgb, var(--tide-danger) 45%, transparent);
  background: color-mix(in srgb, var(--tide-danger) 8%, transparent);
}

.risk h2 {
  margin: 0 0 8px;
  font-size: var(--tide-font-base);
  color: var(--tide-danger);
}

.risk p {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.85;
}

.score-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: var(--tide-space-5) var(--tide-space-4);
  border-radius: var(--tide-radius);
  background: linear-gradient(
    135deg,
    color-mix(in srgb, var(--tide-primary) 12%, var(--tide-surface)),
    var(--tide-surface)
  );
  border: 1px solid var(--tide-border);
}

.score-main {
  display: flex;
  align-items: baseline;
  gap: 4px;
}

.score-num {
  font-size: 48px;
  font-weight: 600;
  line-height: 1;
  font-variant-numeric: tabular-nums;
}

.score-unit {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.score-side {
  display: flex;
  flex-direction: column;
  align-items: flex-end;
  gap: 4px;
}

.level {
  font-size: var(--tide-font-lg);
}

.delta {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.panel {
  padding: var(--tide-space-4);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.panel h2 {
  margin: 0 0 var(--tide-space-3);
  font-size: var(--tide-font-base);
}

.panel.muted {
  background: color-mix(in srgb, var(--tide-border) 25%, var(--tide-surface));
}

.panel.minor {
  border-color: color-mix(in srgb, var(--tide-info) 40%, transparent);
  background: color-mix(in srgb, var(--tide-info) 7%, transparent);
}

.prose {
  margin: 0 0 var(--tide-space-2);
  font-size: var(--tide-font-sm);
  line-height: 1.9;
}

.prose:last-child {
  margin-bottom: 0;
}

.bar-list {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
}

.bar-row {
  display: grid;
  grid-template-columns: 88px 1fr 32px;
  align-items: center;
  gap: var(--tide-space-2);
  font-size: var(--tide-font-sm);
}

.bar-name {
  color: var(--tide-text-muted);
}

.bar-track {
  height: 6px;
  border-radius: 999px;
  background: var(--tide-border);
  overflow: hidden;
}

.bar-track i {
  display: block;
  height: 100%;
  border-radius: 999px;
  background: var(--tide-primary);
}

.bar-val {
  text-align: right;
  font-variant-numeric: tabular-nums;
}

.dims {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-3);
}

.dim-labels {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: var(--tide-text-muted);
  margin-bottom: 4px;
}

.dim-labels .win {
  color: var(--tide-primary);
  font-weight: 600;
}

.dim-track {
  display: flex;
  height: 8px;
  border-radius: 999px;
  overflow: hidden;
  background: var(--tide-border);
}

.dim-track i {
  display: block;
  height: 100%;
  background: var(--tide-border);
}

.dim-track i.win {
  background: var(--tide-primary);
}

.tie-note {
  margin: 0 0 var(--tide-space-3);
  font-size: var(--tide-font-sm);
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.actions-list {
  margin: 0;
  padding-left: 20px;
  font-size: var(--tide-font-sm);
  line-height: 1.9;
}

.disclaimer {
  padding: var(--tide-space-4);
  border-radius: var(--tide-radius);
  border: 1px dashed color-mix(in srgb, var(--tide-text-muted) 40%, transparent);
  background: color-mix(in srgb, var(--tide-border) 18%, transparent);
}

.disclaimer h2 {
  margin: 0 0 var(--tide-space-2);
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.disclaimer p {
  margin: 0 0 var(--tide-space-2);
  font-size: var(--tide-font-sm);
  line-height: 1.85;
  color: var(--tide-text-muted);
}

.disclaimer p:last-child {
  margin-bottom: 0;
}

.result-actions {
  display: flex;
  gap: var(--tide-space-2);
}

/* ---------- 历史 ---------- */
.picker {
  max-width: 280px;
}

.trend-note {
  margin: var(--tide-space-2) 0 0;
  font-size: 12px;
  color: var(--tide-text-muted);
}

.hist-list {
  display: flex;
  flex-direction: column;
}

.hist-row {
  display: grid;
  grid-template-columns: 96px 56px 1fr auto;
  align-items: center;
  gap: var(--tide-space-2);
  padding: 10px 0;
  border-bottom: 1px solid var(--tide-border);
  font-size: var(--tide-font-sm);
}

.hist-row:last-child {
  border-bottom: none;
}

.hist-date {
  color: var(--tide-text-muted);
  font-variant-numeric: tabular-nums;
}

.hist-score {
  font-weight: 600;
  font-variant-numeric: tabular-nums;
}

.hist-risk {
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 11px;
  background: color-mix(in srgb, var(--tide-danger) 12%, transparent);
  color: var(--tide-danger);
}

.empty {
  margin: 0;
  padding: var(--tide-space-4);
  text-align: center;
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}
</style>
