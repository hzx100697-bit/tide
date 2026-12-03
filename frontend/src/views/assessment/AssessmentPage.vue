<script setup lang="ts">
import { ref, computed } from 'vue'
import { useRouter } from 'vue-router'
import { InfoFilled, CircleCheck } from '@element-plus/icons-vue'

/**
 * 测评页（FR-45 ~ FR-52）。
 *
 * 骨架阶段只实现单份量表（PHQ-9 结构的 9 题版）的完整答题与计分，
 * 用于验证「答题 → 计分 → 分级提示 → 建议动作」这条链路。
 *
 * 【必须讲清的一件事】量表给出的是「分数区间」，不是诊断。
 * PHQ-9 的 10 分以上只说明「值得进一步评估」，确诊需要临床访谈。
 * 页面上任何位置都不能出现「你有中度抑郁」这类表述——这是伦理要求，不是措辞偏好。
 */

const router = useRouter()

interface Option {
  value: number
  label: string
}

interface Question {
  id: number
  text: string
}

/** 计分选项：0~3 四档，与 PHQ-9 一致 */
const options: Option[] = [
  { value: 0, label: '完全没有' },
  { value: 1, label: '有几天' },
  { value: 2, label: '一半以上的天数' },
  { value: 3, label: '几乎每天' }
]

const questions: Question[] = [
  { id: 1, text: '做事时提不起劲或没有兴趣' },
  { id: 2, text: '感到心情低落、沮丧或绝望' },
  { id: 3, text: '入睡困难、睡不安稳或睡得过多' },
  { id: 4, text: '感觉疲倦或没有活力' },
  { id: 5, text: '食欲不振或吃得太多' },
  { id: 6, text: '觉得自己很糟，或觉得自己很失败，或让自己、家人失望' },
  { id: 7, text: '对事物专注有困难，例如看报纸或看电视时' },
  { id: 8, text: '动作或说话速度缓慢到别人已经察觉，或正好相反——烦躁、坐立不安、动得比平时多' },
  { id: 9, text: '有不如死掉或用某种方式伤害自己的念头' }
]

const answers = ref<Record<number, number>>({})
const submitted = ref(false)

const answeredCount = computed(() => Object.keys(answers.value).length)
const allAnswered = computed(() => answeredCount.value === questions.length)

const totalScore = computed(() =>
  questions.reduce((sum, q) => sum + (answers.value[q.id] ?? 0), 0)
)

/**
 * 分级只用于「下一步做什么」的建议，不给状态命名。
 * 注意第 9 题的独立处理：任何非零作答都必须单独提示求助渠道，
 * 不能被总分稀释——总分 8 分但第 9 题答了 2 分，风险高于总分 15 分但第 9 题为 0。
 */
const band = computed(() => {
  const s = totalScore.value
  if (s <= 4) {
    return {
      level: 'low',
      title: '分数处在较低区间',
      advice: '当前得分不高。可以继续记录心情，观察变化趋势；如果某些天明显变差，再回来看。',
      action: '保持记录'
    }
  }
  if (s <= 9) {
    return {
      level: 'mild',
      title: '分数处在轻度区间',
      advice: '建议先尝试自助练习（呼吸、行为激活、思维记录）。两周后再测一次，看是否在变化。',
      action: '去看看练习'
    }
  }
  if (s <= 14) {
    return {
      level: 'moderate',
      title: '分数处在中度区间',
      advice: '这个区间通常值得和专业的人聊一次。学校心理中心一般免费且保密，可以作为第一步。',
      action: '了解求助渠道'
    }
  }
  if (s <= 19) {
    return {
      level: 'high',
      title: '分数处在偏高区间',
      advice: '建议尽快联系专业机构或学校心理中心做一次面谈。这不是「严重」的判定，只是说明自己扛的性价比变低了。',
      action: '了解求助渠道'
    }
  }
  return {
    level: 'severe',
    title: '分数处在较高区间',
    advice: '强烈建议尽快联系专业人员。如果同时出现伤害自己的念头，请优先使用下方安全计划中的紧急联系方式。',
    action: '打开安全计划'
  }
})

const ninth = computed(() => answers.value[9] ?? 0)
const showNinthWarn = computed(() => submitted.value && ninth.value > 0)

function pick(qid: number, val: number) {
  answers.value = { ...answers.value, [qid]: val }
}

function submit() {
  if (!allAnswered.value) return
  submitted.value = true
  // 提交后滚到结果区，避免用户以为没提交成功
  requestAnimationFrame(() => {
    document.getElementById('result')?.scrollIntoView({ behavior: 'smooth', block: 'start' })
  })
}

function retake() {
  answers.value = {}
  submitted.value = false
}

function goAction() {
  if (band.value.level === 'severe' || band.value.level === 'moderate' || band.value.level === 'high') {
    router.push({ name: 'safety' })
    return
  }
  if (band.value.level === 'mild') {
    router.push({ name: 'exercise' })
    return
  }
  router.push({ name: 'record' })
}
</script>

<template>
  <div class="assessment">
    <header class="head">
      <h1>情绪自评</h1>
      <p class="sub">
        下面 9 个问题问的是<strong>最近两周</strong>的状态。
        请按实际感受选择，不用考虑「应该怎样」。
      </p>
    </header>

    <div class="notice">
      <el-icon class="notice-ico"><InfoFilled /></el-icon>
      <div>
        <p class="notice-title">这不是诊断</p>
        <p>
          量表只能反映「这段时间的状态大致在哪个区间」，不能判断你是否有某种疾病。
          确诊需要专业人员进行临床访谈。请把结果当作一个提示，而不是一个结论。
        </p>
      </div>
    </div>

    <section class="questions">
      <article v-for="q in questions" :key="q.id" class="q">
        <p class="q-text">
          <span class="q-no">{{ q.id }}</span>
          {{ q.text }}
        </p>
        <div class="opts">
          <button
            v-for="o in options"
            :key="o.value"
            class="opt"
            :class="{ active: answers[q.id] === o.value }"
            @click="pick(q.id, o.value)"
          >
            {{ o.label }}
          </button>
        </div>
      </article>
    </section>

    <div class="submit-bar">
      <span class="progress">已答 {{ answeredCount }} / {{ questions.length }}</span>
      <div class="submit-ops">
        <el-button v-if="submitted" @click="retake">重新作答</el-button>
        <el-button type="primary" :disabled="!allAnswered" @click="submit">
          {{ submitted ? '重新查看结果' : '查看结果' }}
        </el-button>
      </div>
    </div>

    <section v-if="submitted" id="result" class="result">
      <div class="score-block" :class="band.level">
        <span class="score-num">{{ totalScore }}</span>
        <span class="score-max">/ 27</span>
        <span class="score-title">{{ band.title }}</span>
      </div>

      <div class="advice">
        <h2>下一步</h2>
        <p>{{ band.advice }}</p>
        <el-button type="primary" plain @click="goAction">{{ band.action }}</el-button>
      </div>

      <!-- 第 9 题独立提示：不能被总分稀释 -->
      <div v-if="showNinthWarn" class="ninth-warn">
        <h2>关于第 9 题</h2>
        <p>
          你在「有不如死掉或伤害自己的念头」这一题上选了「{{ options[ninth].label }}」。
          无论总分是多少，这一题的任何非零作答都值得被认真对待。
        </p>
        <p>
          请打开安全计划，里面有可以立刻联系的人和电话。如果此刻有具体的计划或已经采取行动，
          请直接拨打 <strong>120</strong>，或让身边的人陪着你。
        </p>
        <el-button type="danger" @click="router.push({ name: 'safety' })">
          打开安全计划
        </el-button>
      </div>

      <div class="disclaimer">
        <el-icon><CircleCheck /></el-icon>
        <p>
          结果只保存在你的账号下，不会自动分享给任何人。
          如果这是第一次测，建议两周后再测一次——单次分数说明不了趋势，趋势才有意义。
        </p>
      </div>
    </section>
  </div>
</template>

<style scoped>
.assessment {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-4);
  max-width: 760px;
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

.notice {
  display: flex;
  gap: var(--tide-space-2);
  padding: var(--tide-space-3);
  border-left: 3px solid var(--tide-info);
  border-radius: 0 var(--tide-radius-sm) var(--tide-radius-sm) 0;
  background: color-mix(in srgb, var(--tide-info) 7%, transparent);
}

.notice-ico {
  flex-shrink: 0;
  margin-top: 2px;
  color: var(--tide-info);
}

.notice-title {
  margin: 0 0 4px;
  font-size: var(--tide-font-sm);
  font-weight: 600;
  color: var(--tide-info);
}

.notice p:last-child {
  margin: 0;
  font-size: 12px;
  line-height: 1.8;
  color: var(--tide-text-muted);
}

.questions {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
}

.q {
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.q-text {
  display: flex;
  gap: var(--tide-space-2);
  margin: 0 0 var(--tide-space-2);
  font-size: var(--tide-font-sm);
  line-height: 1.7;
}

.q-no {
  flex-shrink: 0;
  display: grid;
  place-items: center;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  font-size: 11px;
  color: var(--tide-text-muted);
  background: color-mix(in srgb, var(--tide-text-muted) 12%, transparent);
}

.opts {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(130px, 1fr));
  gap: 6px;
}

.opt {
  padding: 8px 10px;
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-sm);
  background: transparent;
  color: var(--tide-text-muted);
  font-size: 13px;
  cursor: pointer;
  transition: all 0.16s;
}

.opt:hover {
  border-color: var(--tide-primary);
  color: var(--tide-primary);
}

.opt.active {
  border-color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
  color: var(--tide-primary);
  font-weight: 600;
}

.submit-bar {
  position: sticky;
  bottom: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: var(--tide-space-2) var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
  box-shadow: 0 -2px 12px rgb(0 0 0 / 4%);
}

.progress {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
  font-variant-numeric: tabular-nums;
}

.submit-ops {
  display: flex;
  gap: var(--tide-space-2);
}

.result {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-3);
  scroll-margin-top: 80px;
}

.score-block {
  display: flex;
  align-items: baseline;
  gap: var(--tide-space-2);
  padding: var(--tide-space-4);
  border: 1px solid var(--tide-border);
  border-left-width: 4px;
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.score-block.low { border-left-color: var(--tide-success); }
.score-block.mild { border-left-color: var(--tide-info); }
.score-block.moderate { border-left-color: var(--tide-warn); }
.score-block.high { border-left-color: var(--tide-warn); }
.score-block.severe { border-left-color: var(--tide-danger); }

.score-num {
  font-size: 44px;
  font-weight: 300;
  line-height: 1;
  color: var(--tide-text);
  font-variant-numeric: tabular-nums;
}

.score-max {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.score-title {
  margin-left: auto;
  font-size: var(--tide-font-sm);
  font-weight: 600;
  color: var(--tide-text-muted);
}

.advice h2,
.ninth-warn h2 {
  margin: 0 0 6px;
  font-size: var(--tide-font-base);
}

.advice {
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.advice p {
  margin: 0 0 var(--tide-space-3);
  font-size: var(--tide-font-sm);
  line-height: 1.8;
  color: var(--tide-text-muted);
}

.ninth-warn {
  padding: var(--tide-space-4);
  border: 1px solid color-mix(in srgb, var(--tide-danger) 40%, var(--tide-border));
  border-radius: var(--tide-radius);
  background: color-mix(in srgb, var(--tide-danger) 6%, var(--tide-surface));
}

.ninth-warn h2 {
  color: var(--tide-danger);
}

.ninth-warn p {
  margin: 0 0 var(--tide-space-2);
  font-size: var(--tide-font-sm);
  line-height: 1.8;
}

.ninth-warn strong {
  color: var(--tide-danger);
}

.disclaimer {
  display: flex;
  gap: var(--tide-space-2);
  padding: var(--tide-space-3);
  border-radius: var(--tide-radius-sm);
  background: color-mix(in srgb, var(--tide-text-muted) 6%, transparent);
  color: var(--tide-text-muted);
}

.disclaimer p {
  margin: 0;
  font-size: 12px;
  line-height: 1.8;
}
</style>
