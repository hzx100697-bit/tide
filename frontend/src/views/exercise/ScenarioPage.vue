<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { exerciseApi } from '@/api'

/**
 * FR-23 情景练习（暴露阶梯）。
 *
 * 按「场景」分组，组内按 level 升序构成阶梯。焦虑度记录两列：
 * 预期（做之前估）与实测（做完打分）——两者差距本身就是疗效证据，
 * 用户看到「以为 70，实际 35」比任何说教都有用。
 *
 * 免责声明必须在创建前确认（ackNotice），因为自助暴露对创伤相关情景有风险。
 */

function v(row: any, key: string) {
  if (row == null) return undefined
  if (row[key] !== undefined) return row[key]
  return row[key.replace(/_([a-z])/g, (_, c) => c.toUpperCase())]
}

const loading = ref(false)
const saving = ref(false)
const data = ref<any>({ groups: [], notice: '', needAck: false })

const dialog = ref(false)
const ackChecked = ref(false)
const form = ref<any>({
  scenario: '',
  level: 1,
  description: '',
  expectAnxiety: 40,
  planDate: '',
  ackNotice: false
})

const groups = computed<any[]>(() => data.value.groups ?? [])
const totalSteps = computed(() => groups.value.reduce((s, g) => s + (g.steps?.length ?? 0), 0))
const totalDone = computed(() => groups.value.reduce((s, g) => s + Number(g.doneCount ?? 0), 0))

async function load() {
  loading.value = true
  try {
    data.value = await exerciseApi.scenarios()
    if (data.value.needAck) ackChecked.value = false
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

function openCreate(scenario = '') {
  form.value = {
    scenario,
    level: 1,
    description: '',
    expectAnxiety: 40,
    planDate: '',
    ackNotice: ackChecked.value
  }
  dialog.value = true
}

async function submit() {
  if (!form.value.scenario.trim()) {
    ElMessage.warning('先给这个情景起个名字，比如「在便利店问店员」')
    return
  }
  if (!form.value.ackNotice) {
    ElMessage.warning('先读一下下方的说明并勾选确认')
    return
  }
  saving.value = true
  try {
    await exerciseApi.createScenario({
      scenario: form.value.scenario.trim(),
      level: form.value.level,
      description: form.value.description || null,
      expectAnxiety: form.value.expectAnxiety,
      planDate: form.value.planDate || null,
      ackNotice: true
    })
    ElMessage.success('已加进阶梯')
    dialog.value = false
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败')
  } finally {
    saving.value = false
  }
}

/** 完成时记录实际焦虑度：与预期对比是这类练习唯一有价值的产出 */
async function complete(step: any) {
  try {
    const { value } = await ElMessageBox.prompt(
      '做完之后，焦虑度实际是多少？（0~100）',
      '记录实测',
      {
        inputPlaceholder: '例如 35',
        inputPattern: /^([0-9]|[1-9][0-9]|100)$/,
        inputErrorMessage: '填 0~100 之间的数字',
        confirmButtonText: '完成这一级'
      }
    )
    await exerciseApi.completeScenario(Number(v(step, 'id')), Number(value))
    ElMessage.success('记下了，往下一级走')
    await load()
  } catch (e: any) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e?.message || '操作失败')
  }
}

async function remove(step: any) {
  try {
    await ElMessageBox.confirm('删除这一级？', '确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await exerciseApi.removeScenario(Number(v(step, 'id')))
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '删除失败')
  }
}

/** 预期 vs 实测的差值：负数表示比想象中轻，这是要突出的信息 */
function gap(step: any): number | null {
  const a = v(step, 'expect_anxiety')
  const b = v(step, 'actual_anxiety')
  if (a == null || b == null) return null
  return Number(b) - Number(a)
}

function anxietyColor(x: any) {
  const n = Number(x ?? 0)
  if (n >= 70) return '#C97B7B'
  if (n >= 40) return '#E0BE7A'
  return '#7FB69B'
}

onMounted(load)
</script>

<template>
  <div class="page" v-loading="loading">
    <header class="head">
      <div>
        <h1>情景练习</h1>
        <p class="sub">把怕的事拆成 10 级，从最轻的一级开始，一级一级往上走</p>
      </div>
      <el-button type="primary" size="small" @click="openCreate()">新建阶梯</el-button>
    </header>

    <el-alert
      v-if="data.notice"
      :title="data.notice"
      type="info"
      :closable="false"
      show-icon
    />

    <div class="stats">
      <div class="stat"><b>{{ totalSteps }}</b><span>阶梯总数</span></div>
      <div class="stat"><b>{{ totalDone }}</b><span>已完成</span></div>
      <div class="stat">
        <b>{{ totalSteps ? Math.round((totalDone / totalSteps) * 100) + '%' : '—' }}</b>
        <span>进度</span>
      </div>
    </div>

    <div v-if="!groups.length" class="empty-card">
      还没有阶梯。想一件你一直在回避、但又想做到的小事 ——
      把它拆成从「几乎不紧张」到「最紧张」的若干级。
    </div>

    <section v-for="g in groups" :key="g.scenario" class="card">
      <div class="card-head">
        <h2>{{ g.scenario }}</h2>
        <span class="count">{{ g.doneCount }}/{{ g.steps.length }}</span>
        <el-button text size="small" @click="openCreate(g.scenario)">加一级</el-button>
      </div>

      <p class="suggestion">{{ g.suggestion }}</p>

      <div class="ladder">
        <div v-for="step in g.steps" :key="v(step, 'id')" class="step" :class="{ done: Number(v(step, 'done')) }">
          <div class="level" :style="{ borderColor: anxietyColor(v(step, 'expect_anxiety')) }">
            {{ v(step, 'level') }}
          </div>
          <div class="step-main">
            <div class="step-title">
              <span>{{ v(step, 'description') || '第 ' + v(step, 'level') + ' 级' }}</span>
              <span v-if="Number(v(step, 'done'))" class="ok">已完成</span>
            </div>
            <div class="step-meta">
              <span v-if="v(step, 'expect_anxiety') != null">
                预期焦虑 <b :style="{ color: anxietyColor(v(step, 'expect_anxiety')) }">{{ v(step, 'expect_anxiety') }}</b>
              </span>
              <span v-if="v(step, 'actual_anxiety') != null">
                实测 <b :style="{ color: anxietyColor(v(step, 'actual_anxiety')) }">{{ v(step, 'actual_anxiety') }}</b>
              </span>
              <span v-if="gap(step) !== null" class="gap" :class="{ better: gap(step)! < 0 }">
                {{ gap(step)! < 0 ? '比预想轻 ' + Math.abs(gap(step)!) : gap(step) === 0 ? '与预想一致' : '比预想重 ' + gap(step) }}
              </span>
              <span v-if="v(step, 'plan_date')">计划 {{ String(v(step, 'plan_date')).slice(0, 10) }}</span>
            </div>
          </div>
          <div class="step-ops">
            <el-button v-if="!Number(v(step, 'done'))" size="small" type="primary" @click="complete(step)">完成</el-button>
            <el-button text size="small" @click="remove(step)">删除</el-button>
          </div>
        </div>
      </div>
    </section>

    <el-dialog v-model="dialog" title="新建阶梯 / 加一级" width="460px">
      <el-form label-width="86px">
        <el-form-item label="情景">
          <el-input v-model="form.scenario" maxlength="128" placeholder="例如「在便利店问店员」" />
        </el-form-item>
        <el-form-item label="层级">
          <el-input-number v-model="form.level" :min="1" :max="10" />
          <span class="form-tip">1 最轻，10 最紧张</span>
        </el-form-item>
        <el-form-item label="这一级做什么">
          <el-input v-model="form.description" type="textarea" :rows="2" maxlength="256" show-word-limit
                    placeholder="具体到动作，比如「走进店里待 2 分钟不说话就出来」" />
        </el-form-item>
        <el-form-item label="预期焦虑">
          <el-slider v-model="form.expectAnxiety" :min="0" :max="100" :step="5" show-input />
          <div class="form-tip">建议 30~40：太低没效果，太高容易直接回避</div>
        </el-form-item>
        <el-form-item label="计划日期">
          <el-date-picker v-model="form.planDate" type="date" value-format="YYYY-MM-DD" placeholder="可留空" />
        </el-form-item>
        <el-form-item label="确认">
          <el-checkbox v-model="form.ackNotice">
            我已阅读说明：这是自助练习，不替代专业治疗；涉及创伤经历请在专业指导下进行
          </el-checkbox>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 16px; }
.head { display: flex; justify-content: space-between; align-items: flex-end; gap: 12px; flex-wrap: wrap; }
h1 { font-size: 20px; margin: 0; color: var(--tide-text); }
.sub { margin: 4px 0 0; color: var(--tide-text-muted); font-size: var(--tide-font-sm); }

.stats { display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px; }
.stat { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 12px; padding: 12px; text-align: center; }
.stat b { display: block; font-size: 20px; color: var(--tide-primary); }
.stat span { font-size: 11px; color: var(--tide-text-muted); }

.card { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 14px; padding: 14px 16px; }
.card-head { display: flex; align-items: center; gap: 8px; }
.card-head h2 { font-size: 15px; margin: 0; color: var(--tide-text); flex: 1; }
.count { font-size: 11px; padding: 0 6px; border-radius: 999px;
  background: color-mix(in srgb, var(--tide-primary) 14%, transparent); color: var(--tide-primary); }
.suggestion { margin: 6px 0 12px; font-size: 12px; color: var(--tide-text-muted); line-height: 1.6; }

.ladder { display: flex; flex-direction: column; gap: 8px; }
.step { display: flex; align-items: center; gap: 10px; padding: 9px 10px;
  border-radius: 10px; border: 1px solid var(--tide-border); }
.step.done { opacity: 0.75; }
.level { width: 26px; height: 26px; flex: none; border-radius: 50%;
  display: grid; place-items: center; font-size: 12px; font-weight: 600;
  color: var(--tide-text); border: 2px solid var(--tide-border); }
.step-main { flex: 1; min-width: 0; }
.step-title { display: flex; gap: 8px; align-items: center; font-size: 13px; color: var(--tide-text); }
.ok { font-size: 10px; color: var(--tide-success, #4a9d7f); }
.step-meta { display: flex; gap: 10px; flex-wrap: wrap; margin-top: 3px; font-size: 11px; color: var(--tide-text-muted); }
.gap.better { color: var(--tide-success, #4a9d7f); }
.step-ops { display: flex; gap: 4px; flex: none; }

.empty-card { background: var(--tide-surface); border: 1px dashed var(--tide-border);
  border-radius: 14px; padding: 24px; font-size: 13px; line-height: 1.8; color: var(--tide-text-muted); }
.form-tip { font-size: 11px; color: var(--tide-text-muted); margin-left: 8px; }
</style>
