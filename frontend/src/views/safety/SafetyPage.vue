<script setup lang="ts">
import { ref, computed } from 'vue'
import { useRouter } from 'vue-router'
import { Phone, Plus, Delete, WarningFilled, Sunny } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'

/**
 * 安全计划页（FR-60 ~ FR-68）。
 *
 * 安全计划（Safety Plan）是自杀预防领域有明确证据支持的干预手段，
 * 标准结构由 Stanley & Brown 提出，共 6 步，顺序不能打乱：
 *   1 识别预警信号 → 2 内部应对策略 → 3 可分散注意力的人与场所
 *      → 4 可求助的人 → 5 可求助的专业机构 → 6 让环境变安全
 *
 * 顺序的道理：越靠前的步骤越不依赖别人，越靠后越依赖外部。
 * 处于危机时人的求助能力是下降的，所以要先给「自己能做的」，
 * 再给「要开口求人的」，最后才是「打专业电话」。
 *
 * 骨架阶段第 1~5 步做成可编辑的本地清单，第 6 步做成提示性内容（环境安全不适宜由应用代为确认）。
 */

const router = useRouter()

interface Step {
  key: string
  no: number
  title: string
  hint: string
  placeholder: string
  items: { id: number; text: string }[]
}

let seq = 100

function makeItems(texts: string[]) {
  return texts.map((t) => ({ id: ++seq, text: t }))
}

const steps = ref<Step[]>([
  {
    key: 'signals',
    no: 1,
    title: '我会出现哪些预警信号',
    hint: '不是「我很难过」这种笼统描述，而是具体到能看见的行为或念头。例如「连续两天不出宿舍门」「反复搜索某个词」。',
    placeholder: '例如：连续两天不出门、把东西送人、觉得「撑不下去了」',
    items: makeItems([])
  },
  {
    key: 'coping',
    no: 2,
    title: '我自己能做的三件事',
    hint: '必须是「不需要任何人配合、现在就能做」的事。写具体的动作，不写「放松一下」。',
    placeholder: '例如：洗个热水澡、下楼走 10 分钟、把 4-7-8 呼吸做 4 轮',
    items: makeItems([])
  },
  {
    key: 'distraction',
    no: 3,
    title: '能让我分心的地方或人',
    hint: '重点是「离开当前环境」。图书馆、便利店、操场都算。',
    placeholder: '例如：去图书馆二楼、去楼下便利店买瓶水',
    items: makeItems([])
  },
  {
    key: 'people',
    no: 4,
    title: '我可以联系的人',
    hint: '写名字和电话。选那种「半夜打过去也不会怪我」的人，通常不是最亲的人，而是最能接住的人。',
    placeholder: '例如：张某某 138-0000-0000',
    items: makeItems([])
  },
  {
    key: 'professional',
    no: 5,
    title: '专业求助渠道',
    hint: '这一栏建议不要清空。下面的号码是全国通用的，保留着不会有坏处。',
    items: makeItems([
      '全国 24 小时心理援助热线 400-161-9995',
      '北京心理危机研究与干预中心 010-8295-1332',
      '紧急医疗 120'
    ]),
    placeholder: '例如：学校心理中心 0773-XXXXXXX'
  }
])

const drafts = ref<Record<string, string>>({})

const doneCount = computed(() => steps.value.filter((s) => s.items.length > 0).length)
const complete = computed(() => doneCount.value >= 4)

function add(step: Step) {
  const text = (drafts.value[step.key] ?? '').trim()
  if (!text) return
  step.items.push({ id: ++seq, text })
  drafts.value[step.key] = ''
}

function remove(step: Step, id: number) {
  step.items = step.items.filter((i) => i.id !== id)
}

function call(phone: string) {
  // 骨架阶段不做真实拨号（网页无法可靠唤起电话），只提示复制
  navigator.clipboard?.writeText(phone).then(
    () => ElMessage.success(`已复制 ${phone}`),
    () => ElMessage.info(phone)
  )
}
</script>

<template>
  <div class="safety">
    <header class="head">
      <h1>我的安全计划</h1>
      <p class="sub">
        在还好的时候写，等不好的时候用。<strong>写一次就够，之后随时可以改。</strong>
      </p>
    </header>

    <!-- 顶部紧急区：任何情况下都置顶，不需要滚动 -->
    <section class="urgent">
      <el-icon class="urgent-ico"><WarningFilled /></el-icon>
      <div class="urgent-body">
        <h2>如果此刻情况紧急</h2>
        <p>有具体的伤害计划、已经开始行动、或已经服用了什么东西——请直接拨打电话，不要先看完这个页面。</p>
        <div class="phones">
          <button class="phone-btn danger" @click="call('120')">
            <el-icon><Phone /></el-icon> 120 急救
          </button>
          <button class="phone-btn" @click="call('4001619995')">
            <el-icon><Phone /></el-icon> 400-161-9995 心理援助
          </button>
          <button class="phone-btn" @click="call('01082951332')">
            <el-icon><Phone /></el-icon> 010-8295-1332 危机干预
          </button>
        </div>
      </div>
    </section>

    <div class="progress">
      <div class="progress-text">
        已完成 {{ doneCount }} / 5 步{{ complete ? '，计划基本可用' : '' }}
      </div>
      <div class="bar"><div class="bar-fill" :style="{ width: (doneCount / 5) * 100 + '%' }" /></div>
      <p class="progress-hint">
        前 5 步至少写 4 步才有实际作用。<strong>第 5 步（专业渠道）默认已填好</strong>，可以不动。
      </p>
    </div>

    <section class="steps">
      <article v-for="s in steps" :key="s.key" class="step" :class="{ filled: s.items.length > 0 }">
        <div class="step-head">
          <span class="no">{{ s.no }}</span>
          <h2>{{ s.title }}</h2>
          <span v-if="s.items.length" class="ok">已填 {{ s.items.length }} 条</span>
        </div>

        <p class="hint">{{ s.hint }}</p>

        <ul v-if="s.items.length" class="items">
          <li v-for="i in s.items" :key="i.id">
            <span class="item-text">{{ i.text }}</span>
            <el-button
              v-if="s.key !== 'professional' || s.items.length > 3"
              text
              size="small"
              :icon="Delete"
              @click="remove(s, i.id)"
            />
          </li>
        </ul>

        <div class="adder">
          <el-input
            v-model="drafts[s.key]"
            :placeholder="s.placeholder"
            size="default"
            @keyup.enter="add(s)"
          />
          <el-button :icon="Plus" @click="add(s)">加一条</el-button>
        </div>
      </article>
    </section>

    <!-- 第 6 步：环境安全，只给建议不让应用代确认 -->
    <section class="env">
      <h2>第 6 步：让环境变安全</h2>
      <p class="env-intro">
        这一步不是填空，是一个动作。在危机时，把危险物品从身边拿开的距离，
        往往比任何一句话都更能降低风险。
      </p>
      <ul class="env-list">
        <li>把药物、刀具等交给室友、家人保管，或锁进需要别人才能打开的地方</li>
        <li>如果住在高层，暂时不要一个人待在有窗的房间</li>
        <li>把这条安全计划截图存在手机相册里——危机时不一定有力气打开应用</li>
        <li>告诉一个具体的人：「如果我发这条消息给你，说明我需要你来找我」</li>
      </ul>
    </section>

    <section class="footer-note">
      <el-icon><Sunny /></el-icon>
      <p>
        写这份计划不代表你一定用得上。它更像灭火器——放着不用最好，
        真要用的时候不需要现找。
      </p>
      <el-button text type="primary" @click="router.push({ name: 'exercise' })">
        去做一次呼吸练习
      </el-button>
    </section>
  </div>
</template>

<style scoped>
.safety {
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

.urgent {
  display: flex;
  gap: var(--tide-space-3);
  padding: var(--tide-space-3);
  border: 1px solid color-mix(in srgb, var(--tide-danger) 40%, var(--tide-border));
  border-left-width: 4px;
  border-radius: var(--tide-radius);
  background: color-mix(in srgb, var(--tide-danger) 6%, var(--tide-surface));
}

.urgent-ico {
  flex-shrink: 0;
  margin-top: 2px;
  font-size: 20px;
  color: var(--tide-danger);
}

.urgent-body h2 {
  margin: 0 0 6px;
  font-size: var(--tide-font-base);
  color: var(--tide-danger);
}

.urgent-body p {
  margin: 0 0 var(--tide-space-3);
  font-size: var(--tide-font-sm);
  line-height: 1.8;
}

.phones {
  display: flex;
  gap: var(--tide-space-2);
  flex-wrap: wrap;
}

.phone-btn {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 8px 14px;
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-sm);
  background: var(--tide-surface);
  color: var(--tide-text);
  font-size: var(--tide-font-sm);
  cursor: pointer;
  transition: all 0.16s;
}

.phone-btn:hover {
  border-color: var(--tide-primary);
  color: var(--tide-primary);
}

.phone-btn.danger {
  border-color: var(--tide-danger);
  color: var(--tide-danger);
  font-weight: 600;
}

.progress {
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.progress-text {
  margin-bottom: var(--tide-space-2);
  font-size: var(--tide-font-sm);
  font-weight: 600;
}

.bar {
  height: 6px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
  overflow: hidden;
}

.bar-fill {
  height: 100%;
  border-radius: 999px;
  background: var(--tide-primary);
  transition: width 0.35s ease;
}

.progress-hint {
  margin: var(--tide-space-2) 0 0;
  font-size: 12px;
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.progress-hint strong {
  color: var(--tide-primary);
}

.steps {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
}

.step {
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.step.filled {
  border-left: 3px solid var(--tide-success);
}

.step-head {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  margin-bottom: 6px;
}

.no {
  display: grid;
  place-items: center;
  width: 22px;
  height: 22px;
  border-radius: 50%;
  font-size: 12px;
  font-weight: 600;
  color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
}

.step-head h2 {
  margin: 0;
  font-size: var(--tide-font-base);
  font-weight: 600;
}

.ok {
  margin-left: auto;
  font-size: 11px;
  color: var(--tide-success);
}

.hint {
  margin: 0 0 var(--tide-space-2);
  font-size: 12px;
  line-height: 1.8;
  color: var(--tide-text-muted);
}

.items {
  margin: 0 0 var(--tide-space-2);
  padding: 0;
  list-style: none;
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.items li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--tide-space-2);
  padding: 6px 10px;
  border-radius: var(--tide-radius-sm);
  background: color-mix(in srgb, var(--tide-primary) 5%, transparent);
  font-size: var(--tide-font-sm);
  line-height: 1.6;
}

.item-text {
  flex: 1;
}

.adder {
  display: flex;
  gap: var(--tide-space-2);
}

.env {
  padding: var(--tide-space-4);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.env h2 {
  margin: 0 0 6px;
  font-size: var(--tide-font-base);
}

.env-intro {
  margin: 0 0 var(--tide-space-2);
  font-size: var(--tide-font-sm);
  line-height: 1.8;
  color: var(--tide-text-muted);
}

.env-list {
  margin: 0;
  padding-left: 18px;
  font-size: var(--tide-font-sm);
  line-height: 2;
  color: var(--tide-text);
}

.footer-note {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  flex-wrap: wrap;
  padding: var(--tide-space-3);
  border-radius: var(--tide-radius-sm);
  background: color-mix(in srgb, var(--tide-accent) 7%, transparent);
}

.footer-note p {
  flex: 1;
  margin: 0;
  font-size: 12px;
  line-height: 1.8;
  color: var(--tide-text-muted);
}
</style>
