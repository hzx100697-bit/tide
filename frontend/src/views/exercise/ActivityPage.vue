<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { exerciseApi } from '@/api'

/**
 * FR-22 行为激活。
 *
 * 两个设计取舍：
 * 1. 内置活动库优先于空白输入。抑郁状态下「想不出能做什么」本身就是症状，
 *    给一份按难度排好的清单，用户只需要挑，不需要创造。
 * 2. 完整呈现「完成率低」的提示，不做鼓励式粉饰。后端 advice 里说的是
 *    「先降到难度 1」，这里原样展示——把失败归因于「计划太大」而不是「你不够努力」。
 */

/** Map 结果集的 key 是数据库列名（snake_case），这里兼容两种写法 */
function v(row: any, key: string) {
  if (row == null) return undefined
  if (row[key] !== undefined) return row[key]
  const camel = key.replace(/_([a-z])/g, (_, c) => c.toUpperCase())
  return row[camel]
}

const loading = ref(false)
const saving = ref(false)
const data = ref<any>({ items: [], library: [], weekTotal: 0, weekDone: 0, advice: null })

const dialog = ref(false)
const form = ref<any>({ title: '', type: 'PLEASURE', difficulty: 2, plannedAt: '', moodBefore: null, note: '' })

const TYPES: Record<string, string> = { PLEASURE: '愉悦', MASTERY: '掌控', BOTH: '两者' }
const DIFF_TEXT = ['', '几乎无门槛', '起身就能做', '要一点精力', '需要计划', '消耗较大']

const pending = computed(() => (data.value.items ?? []).filter((i: any) => !Number(v(i, 'completed'))))
const doneList = computed(() => (data.value.items ?? []).filter((i: any) => Number(v(i, 'completed'))))
const rate = computed(() => {
  const t = Number(data.value.weekTotal ?? 0)
  if (!t) return null
  return Math.round((Number(data.value.weekDone ?? 0) / t) * 100)
})

/** 活动库按难度分组，难度 1 排最前 */
const libraryGroups = computed(() => {
  const map = new Map<number, any[]>()
  for (const it of data.value.library ?? []) {
    const d = Number(it.difficulty ?? 1)
    if (!map.has(d)) map.set(d, [])
    map.get(d)!.push(it)
  }
  return [...map.entries()].sort((a, b) => a[0] - b[0]).map(([d, items]) => ({ difficulty: d, items }))
})

async function load() {
  loading.value = true
  try {
    data.value = await exerciseApi.activities()
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

/** 从活动库一键加入：只填标题/类型/难度，计划时间留空表示「今天随时」 */
async function quickAdd(item: any) {
  try {
    const r: any = await exerciseApi.createActivity({
      title: item.title,
      type: item.type,
      difficulty: item.difficulty
    })
    if (r?.hint) ElMessage.warning(r.hint)
    else ElMessage.success('已加入今天的清单')
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '添加失败')
  }
}

function openCreate() {
  form.value = { title: '', type: 'PLEASURE', difficulty: 2, plannedAt: '', moodBefore: null, note: '' }
  dialog.value = true
}

async function submit() {
  if (!form.value.title.trim()) {
    ElMessage.warning('先写一件想做的事')
    return
  }
  saving.value = true
  try {
    const body: any = {
      title: form.value.title.trim(),
      type: form.value.type,
      difficulty: form.value.difficulty
    }
    if (form.value.plannedAt) body.plannedAt = form.value.plannedAt.replace('T', ' ') + ':00'
    if (form.value.moodBefore != null) body.moodBefore = form.value.moodBefore
    if (form.value.note) body.note = form.value.note
    const r: any = await exerciseApi.createActivity(body)
    if (r?.hint) ElMessage.warning(r.hint)
    else ElMessage.success('已保存')
    dialog.value = false
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败')
  } finally {
    saving.value = false
  }
}

/** 完成时顺手记一个完成后的心情：这是行为激活的核心数据，不给就先空着 */
async function complete(row: any) {
  try {
    const { value } = await ElMessageBox.prompt('完成后心情如何？（0~100，可留空）', '记录完成', {
      inputPlaceholder: '例如 55',
      inputPattern: /^$|^([0-9]|[1-9][0-9]|100)$/,
      inputErrorMessage: '填 0~100 之间的数字',
      confirmButtonText: '完成了',
      cancelButtonText: '取消'
    })
    const mood = value ? Number(value) : undefined
    await exerciseApi.completeActivity(Number(v(row, 'id')), mood)
    ElMessage.success('记下了')
    await load()
  } catch (e: any) {
    if (e === 'cancel' || e === 'close') return
    ElMessage.error(e?.message || '操作失败')
  }
}

async function undo(row: any) {
  try {
    await exerciseApi.undoActivity(Number(v(row, 'id')))
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '操作失败')
  }
}

async function remove(row: any) {
  try {
    await ElMessageBox.confirm('删除这条活动安排？', '确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await exerciseApi.removeActivity(Number(v(row, 'id')))
    ElMessage.success('已删除')
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '删除失败')
  }
}

function fmtTime(s: any) {
  if (!s) return ''
  const str = String(s).replace('T', ' ')
  // 后端返回 yyyy-MM-dd HH:mm:ss，只留到分钟
  return str.slice(0, 16)
}

onMounted(load)
</script>

<template>
  <div class="page" v-loading="loading">
    <header class="head">
      <div>
        <h1>行为激活</h1>
        <p class="sub">先动起来，情绪跟上得慢一些 —— 这是正常的</p>
      </div>
      <el-button type="primary" size="small" @click="openCreate">自己写一件</el-button>
    </header>

    <div class="stats">
      <div class="stat">
        <b>{{ data.weekDone ?? 0 }}</b>
        <span>本周完成</span>
      </div>
      <div class="stat">
        <b>{{ data.weekTotal ?? 0 }}</b>
        <span>本周安排</span>
      </div>
      <div class="stat">
        <b>{{ rate === null ? '—' : rate + '%' }}</b>
        <span>完成率</span>
      </div>
    </div>

    <el-alert
      v-if="data.advice"
      :title="data.advice"
      type="warning"
      :closable="false"
      show-icon
    />

    <!-- 今天的清单 -->
    <section class="card">
      <div class="card-head">
        <h2>待完成</h2>
        <span class="count">{{ pending.length }}</span>
      </div>
      <div v-if="!pending.length" class="empty">
        还没有安排。从下面的清单里挑一件最不费力的，加进来就算开始。
      </div>
      <div v-else class="list">
        <div v-for="row in pending" :key="v(row, 'id')" class="item">
          <div class="item-main">
            <div class="title-row">
              <span class="dot" :class="'d' + v(row, 'difficulty')" />
              <span class="title">{{ v(row, 'title') }}</span>
              <el-tag size="small" effect="plain">{{ TYPES[v(row, 'activity_type')] || '愉悦' }}</el-tag>
              <el-tag size="small" type="info" effect="plain">难度 {{ v(row, 'difficulty') }}</el-tag>
            </div>
            <div class="meta">
              <span v-if="fmtTime(v(row, 'planned_at'))">计划 {{ fmtTime(v(row, 'planned_at')) }}</span>
              <span v-if="v(row, 'mood_before') != null">开始前心情 {{ v(row, 'mood_before') }}</span>
              <span v-if="v(row, 'note')">{{ v(row, 'note') }}</span>
            </div>
          </div>
          <div class="item-ops">
            <el-button type="primary" size="small" @click="complete(row)">完成</el-button>
            <el-button text size="small" @click="remove(row)">删除</el-button>
          </div>
        </div>
      </div>
    </section>

    <!-- 已完成 -->
    <section v-if="doneList.length" class="card">
      <div class="card-head">
        <h2>已完成</h2>
        <span class="count">{{ doneList.length }}</span>
      </div>
      <div class="list">
        <div v-for="row in doneList" :key="v(row, 'id')" class="item done">
          <div class="item-main">
            <div class="title-row">
              <span class="check">✓</span>
              <span class="title">{{ v(row, 'title') }}</span>
              <span v-if="v(row, 'mood_after') != null" class="delta">
                心情 {{ v(row, 'mood_before') ?? '—' }} → {{ v(row, 'mood_after') }}
              </span>
            </div>
            <div class="meta">
              <span v-if="fmtTime(v(row, 'completed_at'))">完成于 {{ fmtTime(v(row, 'completed_at')) }}</span>
            </div>
          </div>
          <div class="item-ops">
            <el-button text size="small" @click="undo(row)">撤销</el-button>
            <el-button text size="small" @click="remove(row)">删除</el-button>
          </div>
        </div>
      </div>
    </section>

    <!-- 活动库 -->
    <section class="card">
      <div class="card-head">
        <h2>活动库</h2>
        <span class="hint">难度从低到高，先挑最不费力的</span>
      </div>
      <div v-for="g in libraryGroups" :key="g.difficulty" class="group">
        <div class="group-head">
          <span class="dot" :class="'d' + g.difficulty" />
          难度 {{ g.difficulty }} · {{ DIFF_TEXT[g.difficulty] }}
        </div>
        <div class="chips">
          <button v-for="it in g.items" :key="it.title" class="chip" :title="it.hint" @click="quickAdd(it)">
            <span class="chip-title">{{ it.title }}</span>
            <span class="chip-hint">{{ it.hint }}</span>
          </button>
        </div>
      </div>
    </section>

    <el-dialog v-model="dialog" title="新增活动安排" width="440px">
      <el-form label-width="82px">
        <el-form-item label="做什么">
          <el-input v-model="form.title" maxlength="128" show-word-limit placeholder="把「打扫房间」写成「擦一次桌子」" />
        </el-form-item>
        <el-form-item label="类型">
          <el-radio-group v-model="form.type">
            <el-radio-button label="PLEASURE">愉悦</el-radio-button>
            <el-radio-button label="MASTERY">掌控</el-radio-button>
            <el-radio-button label="BOTH">两者</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="难度">
          <el-slider v-model="form.difficulty" :min="1" :max="5" :step="1" show-stops />
          <div class="form-tip">{{ DIFF_TEXT[form.difficulty] }}</div>
        </el-form-item>
        <el-form-item label="计划时间">
          <el-date-picker
            v-model="form.plannedAt"
            type="datetime"
            placeholder="留空 = 今天随时"
            format="YYYY-MM-DD HH:mm"
            value-format="YYYY-MM-DDTHH:mm"
          />
        </el-form-item>
        <el-form-item label="此刻心情">
          <el-slider v-model="form.moodBefore" :min="0" :max="100" :step="5" show-input />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.note" type="textarea" :rows="2" maxlength="256" show-word-limit />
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
.stat {
  background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 12px; padding: 12px; text-align: center;
}
.stat b { display: block; font-size: 20px; color: var(--tide-primary); }
.stat span { font-size: 11px; color: var(--tide-text-muted); }

.card {
  background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 14px; padding: 14px 16px;
}
.card-head { display: flex; align-items: center; gap: 8px; margin-bottom: 10px; }
.card-head h2 { font-size: 14px; margin: 0; color: var(--tide-text); }
.count {
  font-size: 11px; padding: 0 6px; border-radius: 999px;
  background: color-mix(in srgb, var(--tide-primary) 14%, transparent);
  color: var(--tide-primary);
}
.hint { font-size: 11px; color: var(--tide-text-muted); }
.empty { font-size: 13px; color: var(--tide-text-muted); padding: 10px 0; line-height: 1.7; }

.list { display: flex; flex-direction: column; gap: 8px; }
.item {
  display: flex; justify-content: space-between; align-items: center; gap: 10px;
  padding: 10px 12px; border-radius: 10px; border: 1px solid var(--tide-border);
}
.item.done { opacity: 0.72; }
.item-main { min-width: 0; flex: 1; }
.title-row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.title { font-size: 14px; color: var(--tide-text); }
.done .title { text-decoration: line-through; color: var(--tide-text-muted); }
.check { color: var(--tide-success, #4a9d7f); font-weight: 700; }
.delta { font-size: 11px; color: var(--tide-text-muted); }
.meta { display: flex; gap: 10px; flex-wrap: wrap; margin-top: 4px; font-size: 11px; color: var(--tide-text-muted); }
.item-ops { display: flex; gap: 4px; flex: none; }

.dot { width: 8px; height: 8px; border-radius: 50%; background: var(--tide-border); flex: none; }
.dot.d1 { background: #7FB69B; }
.dot.d2 { background: #8FB8C8; }
.dot.d3 { background: #E0BE7A; }
.dot.d4 { background: #DE9B6C; }
.dot.d5 { background: #C97B7B; }

.group + .group { margin-top: 14px; }
.group-head {
  display: flex; align-items: center; gap: 6px;
  font-size: 12px; color: var(--tide-text-muted); margin-bottom: 8px;
}
.chips { display: flex; flex-wrap: wrap; gap: 8px; }
.chip {
  display: flex; flex-direction: column; align-items: flex-start; gap: 2px;
  padding: 7px 11px; border-radius: 10px; cursor: pointer; text-align: left;
  border: 1px solid var(--tide-border); background: transparent;
  transition: border-color .2s, background .2s;
}
.chip:hover { border-color: var(--tide-primary); background: color-mix(in srgb, var(--tide-primary) 6%, transparent); }
.chip-title { font-size: 13px; color: var(--tide-text); }
.chip-hint { font-size: 10px; color: var(--tide-text-muted); }
.form-tip { font-size: 11px; color: var(--tide-text-muted); margin-top: 2px; }

@media (max-width: 640px) {
  .item { flex-direction: column; align-items: flex-start; }
  .item-ops { align-self: flex-end; }
}
</style>
