<script setup lang="ts">
import { ref, computed, onBeforeUnmount } from 'vue'
import { useRouter } from 'vue-router'
import { VideoPlay, VideoPause, RefreshLeft } from '@element-plus/icons-vue'

/**
 * CBT 练习页（FR-24 ~ FR-32）。
 *
 * 骨架阶段只把「呼吸练习」做成可运行的完整交互——它不依赖后端、不消耗配额，
 * 且是唯一能在 1 分钟内验证「用户真的会跟着做」的练习。
 * 其余练习保留入口与说明，具体表单在下一阶段接入。
 *
 * 设计约束：所有计时基于时间戳差值而非累加 setInterval，
 * 因为定时器在后台标签页会被浏览器节流到 1 次/秒甚至暂停，累加必然漂移。
 */

const router = useRouter()

type PracticeCode =
  | 'breath478' | 'box' | 'thought7' | 'behavior' | 'scenario' | 'body'

interface Practice {
  code: PracticeCode
  title: string
  brief: string
  suited: string
  /** 单轮时长（秒），仅呼吸类使用 */
  phases?: { label: string; seconds: number }[]
  rounds?: number
  ready: boolean
}

const practices: Practice[] = [
  {
    code: 'breath478',
    title: '4-7-8 呼吸',
    brief: '吸气 4 秒、屏息 7 秒、呼气 8 秒。呼气比吸气长，是让身体从备战状态退出的关键。',
    suited: '急性焦虑、心跳快、躺下脑子停不下来',
    phases: [
      { label: '吸气', seconds: 4 },
      { label: '屏息', seconds: 7 },
      { label: '呼气', seconds: 8 }
    ],
    rounds: 4,
    ready: true
  },
  {
    code: 'box',
    title: '箱式呼吸',
    brief: '吸 4、屏 4、呼 4、屏 4，四段等长。用于需要保持清醒但情绪激动时。',
    suited: '开会前、发言前、与人争执后',
    phases: [
      { label: '吸气', seconds: 4 },
      { label: '屏息', seconds: 4 },
      { label: '呼气', seconds: 4 },
      { label: '屏息', seconds: 4 }
    ],
    rounds: 4,
    ready: true
  },
  {
    code: 'thought7',
    title: '七栏思维记录',
    brief: '情境 → 情绪 → 自动思维 → 支持证据 → 反对证据 → 替代思维 → 结果。',
    suited: '反复想同一件事、情绪强烈但说不清原因',
    ready: false
  },
  {
    code: 'behavior',
    title: '行为激活',
    brief: '不等心情好了再行动，而是先安排一个 5 分钟内能完成的小动作。',
    suited: '低落、拖延、提不起劲',
    ready: false
  },
  {
    code: 'scenario',
    title: '渐进式情景练习',
    brief: '把回避的场景拆成 5 级，从最轻的一级开始，只在能承受时前进。',
    suited: '明确的回避行为、社交紧张',
    ready: false
  },
  {
    code: 'body',
    title: '身体扫描',
    brief: '从脚趾到头顶逐段注意身体感觉，不评判、不改变，只是注意。',
    suited: '麻木、解离、躺床上清醒',
    ready: false
  }
]

// ---------------- 呼吸计时器 ----------------

const activeCode = ref<PracticeCode | null>(null)
const running = ref(false)
const phaseIndex = ref(0)
const roundIndex = ref(1)
const remaining = ref(0)
/** 当前阶段结束的时间戳；用时间戳算差值，不用累加 */
let phaseEndsAt = 0
let timer: number | null = null

const active = computed(() => practices.find((p) => p.code === activeCode.value) ?? null)
const phases = computed(() => active.value?.phases ?? [])
const currentPhase = computed(() => phases.value[phaseIndex.value] ?? null)
const totalRounds = computed(() => active.value?.rounds ?? 1)

/** 圆环进度：0 → 1 表示当前阶段走完 */
const progress = computed(() => {
  const p = currentPhase.value
  if (!p || p.seconds <= 0) return 0
  return 1 - remaining.value / p.seconds
})

const ringOffset = computed(() => {
  const r = 54
  const c = 2 * Math.PI * r
  return c * (1 - progress.value)
})

const finished = computed(
  () => activeCode.value !== null && roundIndex.value > totalRounds.value
)

function clearTimer() {
  if (timer !== null) {
    window.clearInterval(timer)
    timer = null
  }
}

function start(code: PracticeCode) {
  const p = practices.find((x) => x.code === code)
  if (!p || !p.phases?.length) return
  clearTimer()
  activeCode.value = code
  running.value = true
  phaseIndex.value = 0
  roundIndex.value = 1
  remaining.value = p.phases[0].seconds
  phaseEndsAt = Date.now() + p.phases[0].seconds * 1000
  tickLoop()
}

function tickLoop() {
  clearTimer()
  timer = window.setInterval(() => {
    if (!running.value) return
    const left = Math.ceil((phaseEndsAt - Date.now()) / 1000)
    remaining.value = Math.max(0, left)
    if (left <= 0) advance()
  }, 200)
}

function advance() {
  const p = active.value
  if (!p || !p.phases) return
  const next = phaseIndex.value + 1
  if (next < p.phases.length) {
    phaseIndex.value = next
  } else {
    // 一轮结束
    if (roundIndex.value >= (p.rounds ?? 1)) {
      roundIndex.value = p.rounds! + 1
      running.value = false
      clearTimer()
      return
    }
    roundIndex.value += 1
    phaseIndex.value = 0
  }
  const ph = p.phases[phaseIndex.value]
  remaining.value = ph.seconds
  phaseEndsAt = Date.now() + ph.seconds * 1000
}

function toggle() {
  if (finished.value) {
    reset()
    return
  }
  if (running.value) {
    running.value = false
    clearTimer()
  } else {
    running.value = true
    // 恢复时以「当前剩余秒数」重新设定终点，避免暂停期间白扣
    phaseEndsAt = Date.now() + remaining.value * 1000
    tickLoop()
  }
}

function reset() {
  clearTimer()
  running.value = false
  activeCode.value = null
  phaseIndex.value = 0
  roundIndex.value = 1
  remaining.value = 0
}

function back() {
  reset()
}

onBeforeUnmount(clearTimer)

function goSelfIndex() {
  router.push({ name: 'self-index' })
}
</script>

<template>
  <div class="exercise">
    <header class="head">
      <h1>CBT 练习</h1>
      <p class="sub">
        不用全都做。<strong>选一个和你此刻状态匹配的</strong>，做完一个就够。
        不知道选哪个，先去
        <el-button text type="primary" size="small" @click="goSelfIndex">自助索引</el-button>
        反查。
      </p>
    </header>

    <!-- 计时器视图：激活练习后覆盖列表 -->
    <section v-if="activeCode && phases.length" class="player">
      <div class="player-head">
        <el-button text size="small" @click="back">← 返回列表</el-button>
        <span class="round">
          第 {{ Math.min(roundIndex, totalRounds) }} / {{ totalRounds }} 轮
        </span>
      </div>

      <div class="circle">
        <svg viewBox="0 0 120 120" class="ring">
          <circle class="track" cx="60" cy="60" r="54" />
          <circle
            class="bar"
            cx="60"
            cy="60"
            r="54"
            :style="{ strokeDashoffset: ringOffset }"
          />
        </svg>
        <div class="center">
          <template v-if="finished">
            <strong class="done">完成</strong>
            <span class="done-sub">做得够好了</span>
          </template>
          <template v-else>
            <strong class="phase">{{ currentPhase?.label }}</strong>
            <span class="count">{{ remaining }}</span>
          </template>
        </div>
      </div>

      <p class="player-hint">
        {{ finished ? '不用立刻感觉变好。做完这一轮，身体已经收到信号。' : '跟着圆环走，呼气时肩膀自然下沉。' }}
      </p>

      <div class="player-ops">
        <el-button
          :type="finished ? 'success' : 'primary'"
          size="large"
          :icon="finished ? RefreshLeft : running ? VideoPause : VideoPlay"
          @click="toggle"
        >
          {{ finished ? '再来一轮' : running ? '暂停' : '继续' }}
        </el-button>
        <el-button size="large" text @click="reset">结束练习</el-button>
      </div>
    </section>

    <!-- 列表视图 -->
    <section v-else class="list">
      <article v-for="p in practices" :key="p.code" class="item">
        <div class="item-head">
          <h3>{{ p.title }}</h3>
          <span v-if="!p.ready" class="badge">下一阶段接入</span>
        </div>
        <p class="brief">{{ p.brief }}</p>
        <p class="suited"><span class="label">适合</span>{{ p.suited }}</p>
        <div class="item-ops">
          <el-button
            v-if="p.ready"
            type="primary"
            plain
            size="small"
            @click="start(p.code)"
          >
            开始
          </el-button>
          <span v-else class="free-tip">不消耗 AI 配额</span>
        </div>
      </article>
    </section>

    <section class="note">
      <h2>关于这些练习</h2>
      <p>
        这些方法来自认知行为疗法（CBT），已有较多研究支持其有效性。
        但它们不是治疗，<strong>也不能替代治疗</strong>。如果情绪持续影响吃饭、睡觉、上学或工作
        超过两周，建议联系学校心理中心或专业机构。
      </p>
    </section>
  </div>
</template>

<style scoped>
.exercise {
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
  line-height: 1.9;
  color: var(--tide-text-muted);
}

.head .sub strong {
  color: var(--tide-primary);
}

/* ---------- 计时器 ---------- */

.player {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--tide-space-3);
  padding: var(--tide-space-5) var(--tide-space-4);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.player-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  width: 100%;
}

.round {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
  font-variant-numeric: tabular-nums;
}

.circle {
  position: relative;
  width: 240px;
  height: 240px;
}

.ring {
  width: 100%;
  height: 100%;
  transform: rotate(-90deg);
}

.track {
  fill: none;
  stroke: color-mix(in srgb, var(--tide-primary) 10%, transparent);
  stroke-width: 6;
}

.bar {
  fill: none;
  stroke: var(--tide-primary);
  stroke-width: 6;
  stroke-linecap: round;
  stroke-dasharray: 339.29;
  transition: stroke-dashoffset 0.2s linear;
}

.center {
  position: absolute;
  inset: 0;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 4px;
}

.phase {
  font-size: var(--tide-font-lg);
  font-weight: 600;
  color: var(--tide-primary);
}

.count {
  font-size: 40px;
  font-weight: 300;
  color: var(--tide-text);
  font-variant-numeric: tabular-nums;
  line-height: 1;
}

.done {
  font-size: var(--tide-font-xl);
  color: var(--tide-success);
}

.done-sub {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.player-hint {
  margin: 0;
  font-size: var(--tide-font-sm);
  text-align: center;
  color: var(--tide-text-muted);
}

.player-ops {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
}

/* ---------- 列表 ---------- */

.list {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: var(--tide-space-3);
}

.item {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.item-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--tide-space-2);
}

.item h3 {
  margin: 0;
  font-size: var(--tide-font-base);
  font-weight: 600;
}

.badge {
  padding: 1px 8px;
  border-radius: 4px;
  font-size: 11px;
  color: var(--tide-text-muted);
  background: color-mix(in srgb, var(--tide-text-muted) 12%, transparent);
  white-space: nowrap;
}

.brief {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.suited {
  margin: 0;
  font-size: 12px;
  color: var(--tide-text-muted);
}

.suited .label {
  margin-right: 6px;
  color: var(--tide-accent);
  font-weight: 600;
}

.item-ops {
  display: flex;
  justify-content: flex-end;
  margin-top: var(--tide-space-2);
  padding-top: var(--tide-space-2);
  border-top: 1px dashed var(--tide-border);
}

.free-tip {
  font-size: 11px;
  color: var(--tide-success);
}

.note {
  padding: var(--tide-space-3);
  border-left: 3px solid var(--tide-accent);
  border-radius: 0 var(--tide-radius-sm) var(--tide-radius-sm) 0;
  background: color-mix(in srgb, var(--tide-accent) 7%, transparent);
}

.note h2 {
  margin: 0 0 6px;
  font-size: var(--tide-font-sm);
  font-weight: 600;
}

.note p {
  margin: 0;
  font-size: 12px;
  line-height: 1.9;
  color: var(--tide-text-muted);
}

.note strong {
  color: var(--tide-danger);
}
</style>
