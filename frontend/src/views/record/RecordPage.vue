<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete } from '@element-plus/icons-vue'
import { recordApi, type MoodRecordVO } from '@/api'

/**
 * 心情记录页（FR-05 ~ FR-08）。
 *
 * 两个刻意的设计：
 * 1 分数用 1~10 的横向滑杆而不是 5 个表情——表情隐含「应该有的样子」，
 *    滑杆只要求一个位置，门槛更低，也避免用户为「选哪个表情」额外消耗注意力；
 * 2 备注不做任何长度或内容校验（仅防 XSS），也不给「写得好不好」的反馈。
 *    一旦开始评价用户写的内容，用户就会开始表演，记录的真实性就没了。
 */

interface Draft {
  recordDate: string
  moodScore: number
  intensity: number
  note: string
}

const today = new Date().toISOString().slice(0, 10)

const form = ref<Draft>({
  recordDate: today,
  moodScore: 5,
  intensity: 5,
  note: ''
})

const list = ref<MoodRecordVO[]>([])
const total = ref(0)
const page = ref(1)
const size = 20
const loading = ref(false)
const submitting = ref(false)

/** 分数到描述词的映射只影响文案，不影响数据 */
const scoreLabel = computed(() => {
  const s = form.value.moodScore
  if (s >= 9) return '很好'
  if (s >= 7) return '还不错'
  if (s >= 5) return '一般'
  if (s >= 3) return '有点低'
  return '很低'
})

const canSubmit = computed(() => !!form.value.recordDate && !submitting.value)

async function load() {
  loading.value = true
  try {
    const r = await recordApi.list(page.value, size)
    list.value = r.items
    total.value = r.total
  } catch {
    list.value = []
    total.value = 0
  } finally {
    loading.value = false
  }
}

async function submit() {
  submitting.value = true
  try {
    await recordApi.create({
      recordDate: form.value.recordDate,
      moodScore: form.value.moodScore,
      intensity: form.value.intensity,
      note: form.value.note.trim() || undefined
    })
    ElMessage.success('已记录')
    // 只清备注，保留日期与分数——同一天连续记录时少点几下
    form.value.note = ''
    page.value = 1
    await load()
  } finally {
    submitting.value = false
  }
}

async function remove(row: MoodRecordVO) {
  // 删除记录是不可逆的，必须二次确认；不用「确认/取消」这种模糊措辞
  try {
    await ElMessageBox.confirm(
      `确定删除 ${row.recordDate} 这条记录吗？删除后无法恢复。`,
      '删除记录',
      { type: 'warning', confirmButtonText: '删除', cancelButtonText: '保留', confirmButtonClass: 'el-button--danger' }
    )
  } catch {
    return
  }
  await recordApi.remove(row.id)
  ElMessage.success('已删除')
  await load()
}

function onPageChange(p: number) {
  page.value = p
  load()
}

onMounted(load)
</script>

<template>
  <div class="record">
    <header class="head">
      <h1>记录心情</h1>
      <p class="sub">
        一次记录大约 20 秒。<strong>只对自己可见</strong>，不做评价，也不生成结论。
      </p>
    </header>

    <section class="form-card">
      <div class="field">
        <label>日期</label>
        <el-date-picker
          v-model="form.recordDate"
          type="date"
          value-format="YYYY-MM-DD"
          :clearable="false"
          style="width: 180px"
        />
      </div>

      <div class="field slider-field">
        <label>
          心情分数
          <span class="score-badge">{{ form.moodScore }} · {{ scoreLabel }}</span>
        </label>
        <el-slider v-model="form.moodScore" :min="1" :max="10" :step="1" show-stops />
        <span class="axis"><span>1 很低</span><span>10 很好</span></span>
      </div>

      <div class="field slider-field">
        <label>
          感受强度
          <span class="score-badge muted">{{ form.intensity }}</span>
        </label>
        <el-slider v-model="form.intensity" :min="1" :max="10" :step="1" show-stops />
        <span class="axis"><span>1 轻微</span><span>10 强烈</span></span>
        <p class="hint">
          分数表示「好不好」，强度表示「有多强烈」。两者独立：
          可以是「分数低但强度也低」（淡淡的低落），也可以是「分数高但强度很高」（非常兴奋）。
        </p>
      </div>

      <div class="field">
        <label>想写点什么（可留空）</label>
        <el-input
          v-model="form.note"
          type="textarea"
          :rows="4"
          maxlength="1000"
          show-word-limit
          placeholder="今天发生了什么？当时脑子里冒出的第一句话是什么？"
        />
      </div>

      <div class="actions">
        <el-button type="primary" :loading="submitting" :disabled="!canSubmit" @click="submit">
          保存记录
        </el-button>
        <span class="privacy">记录内容加密存储，不用于训练模型。</span>
      </div>
    </section>

    <section class="history">
      <h2>历史记录 <span class="count">共 {{ total }} 条</span></h2>

      <div v-loading="loading" class="list">
        <div v-if="!list.length" class="empty">
          <p>还没有记录。</p>
        </div>

        <article v-for="row in list" :key="row.id" class="item">
          <div class="item-left">
            <span class="date">{{ row.recordDate }}</span>
            <span class="score" :class="row.moodScore >= 7 ? 'good' : row.moodScore >= 4 ? 'mid' : 'low'">
              {{ row.moodScore }}
            </span>
            <span class="intensity">强度 {{ row.intensity }}</span>
          </div>
          <p class="note">{{ row.note || '（未写备注）' }}</p>
          <el-button text type="danger" size="small" :icon="Delete" @click="remove(row)">
            删除
          </el-button>
        </article>
      </div>

      <el-pagination
        v-if="total > size"
        layout="prev, pager, next"
        :current-page="page"
        :page-size="size"
        :total="total"
        @current-change="onPageChange"
      />
    </section>
  </div>
</template>

<style scoped>
.record {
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

.form-card {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-4);
  padding: var(--tide-space-4);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.field {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
}

.field > label {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  font-size: var(--tide-font-sm);
  font-weight: 600;
  color: var(--tide-text);
}

.score-badge {
  padding: 1px 8px;
  border-radius: 4px;
  font-size: 12px;
  font-weight: 600;
  color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
}

.score-badge.muted {
  color: var(--tide-text-muted);
  background: color-mix(in srgb, var(--tide-text-muted) 12%, transparent);
}

.axis {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: var(--tide-text-muted);
}

.hint {
  margin: 0;
  padding: var(--tide-space-2);
  border-radius: var(--tide-radius-sm);
  font-size: 12px;
  line-height: 1.7;
  color: var(--tide-text-muted);
  background: color-mix(in srgb, var(--tide-primary) 6%, transparent);
}

.actions {
  display: flex;
  align-items: center;
  gap: var(--tide-space-3);
  padding-top: var(--tide-space-2);
  border-top: 1px solid var(--tide-border);
}

.privacy {
  font-size: 12px;
  color: var(--tide-text-muted);
}

.history h2 {
  display: flex;
  align-items: baseline;
  gap: var(--tide-space-2);
  margin: 0 0 var(--tide-space-2);
  font-size: var(--tide-font-lg);
}

.count {
  font-size: var(--tide-font-sm);
  font-weight: 400;
  color: var(--tide-text-muted);
}

.list {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
  min-height: 60px;
}

.item {
  display: grid;
  grid-template-columns: auto 1fr auto;
  align-items: center;
  gap: var(--tide-space-3);
  padding: var(--tide-space-2) var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-sm);
  background: var(--tide-surface);
}

.item-left {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
}

.date {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
  font-variant-numeric: tabular-nums;
}

.score {
  display: grid;
  place-items: center;
  width: 26px;
  height: 26px;
  border-radius: 7px;
  font-size: var(--tide-font-sm);
  font-weight: 600;
}

.score.good { color: var(--tide-success); background: color-mix(in srgb, var(--tide-success) 14%, transparent); }
.score.mid { color: var(--tide-warn); background: color-mix(in srgb, var(--tide-warn) 14%, transparent); }
.score.low { color: var(--tide-danger); background: color-mix(in srgb, var(--tide-danger) 14%, transparent); }

.intensity {
  font-size: 12px;
  color: var(--tide-text-muted);
}

.note {
  margin: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: var(--tide-font-sm);
  color: var(--tide-text);
}

.empty {
  padding: var(--tide-space-4);
  text-align: center;
  border: 1px dashed var(--tide-border);
  border-radius: var(--tide-radius);
  color: var(--tide-text-muted);
  font-size: var(--tide-font-sm);
}

@media (max-width: 640px) {
  .item {
    grid-template-columns: 1fr;
    gap: var(--tide-space-2);
  }
  .note {
    white-space: normal;
  }
}
</style>
