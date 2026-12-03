<script setup lang="ts">
import { ref, computed, onMounted, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Delete } from '@element-plus/icons-vue'
import {
  recordApi,
  emotionApi,
  colorApi,
  type EmotionCategory,
  type MoodRecordVO,
  type MoodSlot
} from '@/api'
import ColorPicker from '@/components/color/ColorPicker.vue'
import TideSea from '@/components/color/TideSea.vue'

/**
 * 心情记录页（FR-09）。
 *
 * 录入按需求书的四个维度组织：
 *   ① 心情大类（8 类）② 细分情绪词 ③ 强度 0~100 ④ 可选备注
 * 加上一个「时段」，用来区分同一天的早 / 中 / 晚。
 *
 * 三个刻意的设计：
 * 1 大类用文字按钮而不是表情图标。表情隐含「应该有的样子」，
 *    而且「焦虑」这类情绪很难用一个脸准确表示，图文不符会让用户选错；
 * 2 细分词是选填。用户常常只能说出「不舒服」，逼他必须挑一个词，
 *    会让人随便点一个交差，反而污染数据；
 * 3 备注不做任何内容校验，也不给「写得好不好」的反馈。
 *    一旦开始评价用户写的内容，用户就会开始表演，记录的真实性就没了。
 */

interface Draft {
  recordDate: string
  emotionId: number | null
  emotionWord: string
  slot: MoodSlot
  intensity: number
  note: string
  /** 色彩配方（FR-10）。空数组表示不选颜色 */
  colors: { hex: string; weight: number }[]
  /** 用户自定义色名 */
  colorName: string
}

/**
 * 取本地日期，不用 toISOString()。
 *
 * <p>toISOString 返回的是 UTC 时间，在东八区凌晨 0~8 点会算成「前一天」，
 * 用户半夜记的心情会被存到昨天。这类偏移只在特定时段复现，极难被发现。
 */
function localToday() {
  const d = new Date()
  const m = String(d.getMonth() + 1).padStart(2, '0')
  const day = String(d.getDate()).padStart(2, '0')
  return `${d.getFullYear()}-${m}-${day}`
}

/** 按当前时间猜默认时段，减少一次点选；猜错了用户改就行，不影响数据 */
function guessSlot(): MoodSlot {
  const h = new Date().getHours()
  if (h >= 5 && h < 11) return 'MORNING'
  if (h >= 11 && h < 18) return 'NOON'
  // 0~4 点多数人还没睡，记成「晚上」比「第二天早上」更符合直觉
  return 'EVENING'
}

const SLOTS: { value: MoodSlot; label: string }[] = [
  { value: 'MORNING', label: '早上' },
  { value: 'NOON', label: '中午' },
  { value: 'EVENING', label: '晚上' },
  { value: 'DAY', label: '全天' }
]

const categories = ref<EmotionCategory[]>([])
const categoriesLoading = ref(false)

const form = ref<Draft>({
  recordDate: localToday(),
  emotionId: null,
  emotionWord: '',
  slot: guessSlot(),
  intensity: 50,
  note: '',
  colors: [],
  colorName: ''
})

/* ---------------- 色彩（FR-10） ---------------- */

/** 服务端返回的混合结果。色名以它为准，前端本地算的只用于即时预览 */
const mixResult = ref<{ hex: string; name: string; meaning: string; interpretation: string } | null>(
  null
)
const mixing = ref(false)

/**
 * 选了色块就向后端要一次结果。
 *
 * debounce 150ms：用户拖动权重滑块时会连续触发，
 * 不防抖等于每移动一格就发一次请求。150ms 是人感觉不到延迟、
 * 又足以把拖动过程中的几十次触发合并成一次的量级。
 */
let mixTimer: number | undefined
watch(
  () => form.value.colors,
  (colors) => {
    window.clearTimeout(mixTimer)
    if (!colors.length) {
      mixResult.value = null
      return
    }
    mixing.value = true
    mixTimer = window.setTimeout(async () => {
      try {
        mixResult.value = await colorApi.preview(
          colors.map((c) => ({ hex: c.hex, weight: c.weight }))
        )
      } catch {
        // 预览失败不该挡住用户记心情——颜色只是增强，不是前置条件
        mixResult.value = null
      } finally {
        mixing.value = false
      }
    }, 150)
  },
  { deep: true }
)

/** 当前选中大类下的细分词，未选大类时为空 */
const currentWords = computed(
  () => categories.value.find((c) => c.id === form.value.emotionId)?.words ?? []
)

const currentCategoryName = computed(
  () => categories.value.find((c) => c.id === form.value.emotionId)?.name ?? ''
)

/** 点同一大类再次点击时取消选中，避免「点错了没法退回」 */
function pickCategory(id: number) {
  if (form.value.emotionId === id) {
    form.value.emotionId = null
    form.value.emotionWord = ''
    return
  }
  form.value.emotionId = id
  // 换了大类，原来选的细分词就不属于新大类了，必须清掉
  form.value.emotionWord = ''
}

/** 细分词同样支持点第二次取消——「说不出具体是哪种」是常见状态 */
function pickWord(name: string) {
  form.value.emotionWord = form.value.emotionWord === name ? '' : name
}

const list = ref<MoodRecordVO[]>([])
const total = ref(0)
const page = ref(1)
const size = 20
const loading = ref(false)
const submitting = ref(false)

/** 强度分档只影响文案，不影响存储值 */
const intensityLabel = computed(() => {
  const v = form.value.intensity
  if (v < 20) return '几乎感觉不到'
  if (v < 40) return '有一点'
  if (v < 60) return '比较明显'
  if (v < 80) return '很强烈'
  return '强烈到占满注意力'
})

const canSubmit = computed(
  () => !!form.value.recordDate && form.value.emotionId !== null && !submitting.value
)

async function loadCategories() {
  categoriesLoading.value = true
  try {
    categories.value = await emotionApi.tree()
  } catch {
    // 字典拉不到时页面不能空着，但也不编造内容：
    // 保留空数组，下方的「请选择心情大类」会自然变成无法提交的状态
    categories.value = []
  } finally {
    categoriesLoading.value = false
  }
}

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
  if (form.value.emotionId === null) {
    ElMessage.warning('请先选一个心情大类')
    return
  }
  submitting.value = true
  try {
    await recordApi.create({
      recordDate: form.value.recordDate,
      emotionId: form.value.emotionId,
      emotionWord: form.value.emotionWord.trim() || undefined,
      slot: form.value.slot,
      intensity: form.value.intensity,
      note: form.value.note.trim() || undefined,
      colors: form.value.colors.length
        ? form.value.colors.map((c) => ({ hex: c.hex, weight: c.weight }))
        : undefined,
      colorName: form.value.colorName.trim() || undefined
    })
    ElMessage.success('已记录')
    // 只清备注与细分词，保留日期、时段、大类——同一时段连着记时少点几下。
    // 强度也归中位，避免用户误以为上次的强度还生效。
    // 色彩同样清空：每次心情的颜色都不一样，留着上一次会误导。
    form.value.note = ''
    form.value.emotionWord = ''
    form.value.intensity = 50
    form.value.colors = []
    form.value.colorName = ''
    mixResult.value = null
    page.value = 1
    await load()
  } finally {
    submitting.value = false
  }
}

async function remove(row: MoodRecordVO) {
  // 删除记录是不可逆的，必须二次确认；不用「确认/取消」这种模糊措辞
  const where = `${row.recordDate} ${row.slotLabel ?? ''}`.trim()
  try {
    await ElMessageBox.confirm(
      `确定删除 ${where} 这条记录吗？删除后无法恢复。`,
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

onMounted(() => {
  loadCategories()
  load()
})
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
      <div class="field row-field">
        <label>日期</label>
        <div class="row">
          <el-date-picker
            v-model="form.recordDate"
            type="date"
            value-format="YYYY-MM-DD"
            :clearable="false"
            style="width: 180px"
          />
          <el-radio-group v-model="form.slot" size="small">
            <el-radio-button v-for="s in SLOTS" :key="s.value" :value="s.value">
              {{ s.label }}
            </el-radio-button>
          </el-radio-group>
        </div>
        <p class="hint">
          <strong>时段</strong>用来区分同一天的早、中、晚——一天可以记多条，
          每条各写各的。选「全天」表示这不是某个具体时刻的感受，而是对这一天的整体印象。
        </p>
      </div>

      <div class="field">
        <label>
          此刻的心情
          <span v-if="currentCategoryName" class="score-badge">{{ currentCategoryName }}</span>
        </label>
        <div v-loading="categoriesLoading" class="chips">
          <button
            v-for="c in categories"
            :key="c.id"
            type="button"
            class="chip"
            :class="{ active: form.emotionId === c.id }"
            @click="pickCategory(c.id)"
          >
            {{ c.name }}
          </button>
          <span v-if="!categoriesLoading && !categories.length" class="tip">
            情绪列表没加载出来，请刷新页面重试。
          </span>
        </div>
        <p class="hint">
          <strong>大类</strong>是「大致朝哪个方向」——愉快、平静、低落、烦躁、焦虑、疲惫、愤怒、羞耻。
          选不出来也不必勉强，挑一个最接近的就行，这里没有正确答案。
        </p>
      </div>

      <div v-if="currentWords.length" class="field">
        <label>
          更具体一点
          <span class="tip">选填，想不出合适的词就跳过</span>
        </label>
        <div class="chips">
          <button
            v-for="w in currentWords"
            :key="w.id"
            type="button"
            class="chip subtle"
            :class="{ active: form.emotionWord === w.name }"
            @click="pickWord(w.name)"
          >
            {{ w.name }}
          </button>
        </div>
        <p class="hint">
          <strong>细分情绪词</strong>是对大类的进一步说明。比如大类选了「焦虑」，
          这里可以点「心慌」「脑子停不下来」。再点一次可以取消选择。
        </p>
      </div>

      <div class="field slider-field">
        <label>
          感受强度
          <span class="score-badge muted">{{ form.intensity }} · {{ intensityLabel }}</span>
        </label>
        <el-slider v-model="form.intensity" :min="0" :max="100" :step="5" />
        <span class="axis"><span>0 几乎没感觉</span><span>100 占满注意力</span></span>
        <p class="hint">
          <strong>强度</strong>问的是「这个感受有多强烈」，与它是好是坏无关。
          同样是焦虑，轻微的分心算 30，坐立难安算 80。
        </p>
      </div>

      <!-- FR-10：选色块 → 混合 → 得到一个色名 -->
      <div class="field color-field">
        <label>
          今天是什么颜色
          <span class="opt">选填</span>
        </label>

        <div class="color-body">
          <ColorPicker v-model="form.colors" />

          <!-- 选完之后的实时结果 -->
          <div v-if="form.colors.length" class="mix-preview">
            <div class="mix-sea">
              <TideSea
                :hex="mixResult?.hex ?? form.colors[0].hex"
                :intensity="form.intensity"
                :date="form.recordDate"
                size="lg"
                :radius="14"
              />
            </div>
            <div class="mix-text">
              <p v-if="mixing" class="mix-name pending">正在混合…</p>
              <template v-else-if="mixResult">
                <p class="mix-name">「{{ mixResult.name }}」</p>
                <p class="mix-meaning">{{ mixResult.meaning }}</p>
                <p class="mix-interp">{{ mixResult.interpretation }}</p>
              </template>

              <el-input
                v-model="form.colorName"
                size="small"
                maxlength="32"
                placeholder="也可以自己起个名字，如「雨后的青苔色」"
                class="rename"
              />
              <p class="mix-hint">自己起的名字会优先显示，系统色名仍然保留。</p>
            </div>
          </div>
        </div>

        <p class="hint">
          颜色来自 <strong>Yale Mood Meter</strong> 的四象限色盘：横轴是心情好坏，
          纵轴是情绪的强弱。最多选 4 个色块，在感知均匀的 CIE Lab 空间混合——
          直接在 RGB 里平均会让红加绿变成脏褐，混出来的颜色全趋同，就失去了区分意义。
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
        <span class="privacy">记录内容仅自己可见，不用于训练模型。</span>
      </div>
    </section>

    <section class="history">
      <h2>历史记录 <span class="count">共 {{ total }} 条</span></h2>

      <div v-loading="loading" class="list">
        <div v-if="!list.length" class="empty">
          <p>还没有记录。</p>
        </div>

        <article v-for="row in list" :key="row.id" class="item">
          <div v-if="row.color" class="item-sea">
            <TideSea
              :hex="row.color.hex"
              :intensity="row.intensity"
              :date="row.recordDate"
              size="sm"
              :radius="8"
            />
          </div>
          <div class="item-left">
            <span class="date">{{ row.recordDate }}</span>
            <span class="slot">{{ row.slotLabel || row.slot }}</span>
            <span class="emotion">
              {{ row.emotionName || '未分类' }}
              <em v-if="row.emotionWord" class="word">· {{ row.emotionWord }}</em>
            </span>
            <span v-if="row.color" class="color-chip">
              {{ row.color.customName || row.color.autoName }}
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

/* 日期与时段并排：两者都是「这条记录属于什么时候」，放一行读起来是一件事 */
.row-field .row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: var(--tide-space-3);
}

/*
  情绪按钮用 flex-wrap 而不是固定列数的 grid：
  大类的字号可能从 2 字到 3 字不等，固定列宽会让「烦躁」和「焦虑」看起来
  间距不一样；让按钮自己按内容定宽、按容器换行，视觉上更整齐。
*/
.chips {
  display: flex;
  flex-wrap: wrap;
  gap: var(--tide-space-2);
  min-height: 32px;
}

.chip {
  padding: 5px 14px;
  border: 1px solid var(--tide-border);
  border-radius: 999px;
  font-size: var(--tide-font-sm);
  color: var(--tide-text);
  background: var(--tide-surface);
  cursor: pointer;
  transition: border-color 0.15s, color 0.15s, background 0.15s;
}

.chip:hover {
  border-color: var(--tide-primary);
  color: var(--tide-primary);
}

.chip.active {
  border-color: var(--tide-primary);
  color: #fff;
  background: var(--tide-primary);
}

/* 细分词视觉上比大类轻一档，避免两级看起来同样重要 */
.chip.subtle {
  font-size: 12px;
  padding: 4px 12px;
  color: var(--tide-text-muted);
}

.chip.subtle.active {
  color: #fff;
  background: color-mix(in srgb, var(--tide-primary) 78%, #000);
  border-color: transparent;
}

.tip {
  font-size: 12px;
  font-weight: 400;
  color: var(--tide-text-muted);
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
  grid-template-columns: auto auto 1fr auto;
  align-items: center;
  gap: var(--tide-space-3);
  padding: var(--tide-space-2) var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-sm);
  background: var(--tide-surface);
}

/* 历史记录左侧的当天海面 */
.item-sea {
  width: 40px;
  height: 40px;
  border-radius: 8px;
  overflow: hidden;
  flex: none;
}

/* 色名小标签：自定义名优先，样式刻意做得比情绪标签轻，
   避免用户一眼看过去不知道哪个是情绪、哪个是颜色 */
.color-chip {
  font-size: 11px;
  color: var(--tide-text-muted);
  padding: 1px 6px;
  border-radius: 4px;
  background: color-mix(in srgb, var(--tide-text) 6%, transparent);
  white-space: nowrap;
}

/* ---------------- 色彩字段（FR-10） ---------------- */

.color-body {
  display: grid;
  grid-template-columns: 1fr;
  gap: var(--tide-space-3);
}

.mix-preview {
  display: grid;
  grid-template-columns: 160px 1fr;
  gap: var(--tide-space-4);
  padding: var(--tide-space-3);
  border: 1px dashed var(--tide-border);
  border-radius: var(--tide-radius);
  background: color-mix(in srgb, var(--tide-primary) 3%, var(--tide-surface));
}

.mix-sea {
  border-radius: 14px;
  overflow: hidden;
}

.mix-text {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-width: 0;
}

.mix-name {
  margin: 0;
  font-size: var(--tide-font-lg);
  font-weight: 600;
  color: var(--tide-text);
}

.mix-name.pending {
  color: var(--tide-text-muted);
  font-weight: 400;
  font-size: var(--tide-font-sm);
}

.mix-meaning {
  margin: 0;
  font-size: var(--tide-font-xs);
  color: var(--tide-text-muted);
}

.mix-interp {
  margin: 0;
  font-size: var(--tide-font-sm);
  color: var(--tide-text);
  line-height: 1.7;
}

.rename {
  margin-top: 4px;
  max-width: 320px;
}

.mix-hint {
  margin: 0;
  font-size: 11px;
  color: var(--tide-text-muted);
}

.opt {
  margin-left: 6px;
  font-size: 11px;
  font-weight: 400;
  color: var(--tide-text-muted);
}

@media (max-width: 720px) {
  .mix-preview {
    grid-template-columns: 1fr;
  }
  .mix-sea {
    max-width: 160px;
  }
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

/* 时段是个小标签，弱化处理：它是分组信息，不是情绪本身 */
.slot {
  padding: 1px 7px;
  border-radius: 4px;
  font-size: 11px;
  color: var(--tide-text-muted);
  background: color-mix(in srgb, var(--tide-text-muted) 10%, transparent);
}

.emotion {
  font-size: var(--tide-font-sm);
  font-weight: 600;
  color: var(--tide-text);
}

/* 细分词用斜体弱化，让「大类 + 细分」读起来有主次 */
.emotion .word {
  font-style: normal;
  font-weight: 400;
  color: var(--tide-text-muted);
}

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
