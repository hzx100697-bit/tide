<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Delete, MagicStick, Check } from '@element-plus/icons-vue'
import {
  thoughtApi,
  type AnalysisResult,
  type DistortionTag,
  type ThoughtRecordVO,
  type ThoughtEmotion,
  type ThoughtRecordPayload
} from '@/api'

/**
 * 七栏思维记录（FR-19）与 AI 扭曲识别（FR-20）。
 *
 * 【为什么是七栏，以及每一栏在做什么】
 * 这不是七个填空框，而是一条有方向的推理链：
 *   1 情境      —— 只写事实，不写评价（「他没回消息」而不是「他无视我」）
 *   2 情绪      —— 当时有哪几种感受，各有多强
 *   3 自动思维  —— 脑子里第一时间冒出的那句话，整份记录要检验的就是它
 *   4 支持证据  —— 有哪些事实支持这个想法（用户通常只想得到这一栏）
 *   5 反对证据  —— 有哪些事实不支持（最难写，也最有价值）
 *   6 替代想法  —— 一个更准确的说法，不是「往好处想」
 *   7 结果      —— 现在感觉如何，和开头比一比
 *
 * 【三个刻意的决定】
 * 1 只有 1 与 3 必填。用户常常写到第 3 栏就写不动了，
 *   这时保存下来比写完整重要。强制七栏必填，结果是一条都不写。
 * 2 情绪存成独立条目而不是一句话。因为「焦虑 80 → 45」是可以看见的证据，
 *   而「好一点了」看不出来。
 * 3 扭曲标签由用户自己勾选，AI 只给建议。判断权在用户手里——
 *   被系统告知「你在以偏概全」和「你看看是不是这样」，感受完全不同。
 */

interface EmotionDraft {
  name: string
  intensity: number
  /** 练习后强度。null 表示还没回访，界面留空而不是填 0 */
  intensityAfter: number | null
}

const distortions = ref<DistortionTag[]>([])
const records = ref<ThoughtRecordVO[]>([])
const loading = ref(false)
const saving = ref(false)
const detecting = ref(false)

/** 正在编辑的记录 id，null 表示新建 */
const editingId = ref<number | null>(null)

const form = ref<{
  situation: string
  autoThought: string
  evidenceFor: string
  evidenceAgainst: string
  alternative: string
  outcome: string
  emotions: EmotionDraft[]
  distortionCodes: string[]
}>({
  situation: '',
  autoThought: '',
  evidenceFor: '',
  evidenceAgainst: '',
  alternative: '',
  outcome: '',
  emotions: [],
  distortionCodes: []
})

/** AI 识别结果。source=RULE 时 notice 非空，页面要显示降级说明 */
const detectResult = ref<AnalysisResult | null>(null)

/** 七栏填写进度，只用于顶部提示，不阻塞保存。口径与后端一致，不含第 8 栏（outcome） */
const filledCount = computed(() => {
  const f = form.value
  let n = 0
  if (f.situation.trim()) n++
  if (f.emotions.length > 0) n++
  if (f.autoThought.trim()) n++
  if (f.evidenceFor.trim()) n++
  if (f.evidenceAgainst.trim()) n++
  if (f.distortionCodes.length > 0) n++
  if (f.alternative.trim()) n++
  return n
})

/**
 * 第 1 栏情境 与 第 2 栏自动思维，**填一个就能存**。
 *
 * 需求书 FR-19 的原话是「情境或自动思维至少填一项」——是「或」。
 * 早先写成两者都必填，等于替用户加了一条需求书没有的限制：
 * 有人只想把那句刺人的话记下来，说不出具体场景，这种记录同样有价值。
 */
const canSave = computed(
  () => form.value.situation.trim() !== '' || form.value.autoThought.trim() !== ''
)

/** 常用情绪，点一下就加上。用户自己想不出词时，给候选比让他空着强 */
const EMOTION_PRESETS = ['焦虑', '难过', '愤怒', '自责', '委屈', '害怕', '羞耻', '无力']

/** 需求书上限 8 条，界面按 8 给位置 */
const MAX_EMOTIONS = 8

function addEmotion(name = '') {
  if (form.value.emotions.length >= MAX_EMOTIONS) {
    ElMessage.warning('一次最多记 8 种情绪。可以先只留最主要的几种')
    return
  }
  form.value.emotions.push({ name, intensity: 60, intensityAfter: null })
}

function removeEmotion(i: number) {
  form.value.emotions.splice(i, 1)
}

function toggleDistortion(code: string) {
  const list = form.value.distortionCodes
  const i = list.indexOf(code)
  if (i >= 0) {
    list.splice(i, 1)
  } else {
    list.push(code)
  }
}

function isChecked(code: string) {
  return form.value.distortionCodes.includes(code)
}

/**
 * 把当前草稿落库，返回记录 id。
 *
 * 抽出来是因为「保存」和「请 AI 看看」都要落库（分析结果必须挂到一条记录上），
 * 两处各写一遍迟早会分叉——比如一边带了 emotions 一边没带。
 */
async function persist(): Promise<number> {
  const payload: ThoughtRecordPayload = {
    situation: form.value.situation.trim() || undefined,
    autoThought: form.value.autoThought.trim() || undefined,
    evidenceFor: form.value.evidenceFor.trim() || undefined,
    evidenceAgainst: form.value.evidenceAgainst.trim() || undefined,
    alternative: form.value.alternative.trim() || undefined,
    outcome: form.value.outcome.trim() || undefined,
    emotions: form.value.emotions
      .filter((e) => e.name.trim())
      .map((e) => ({
        name: e.name.trim(),
        intensity: e.intensity,
        intensityAfter: e.intensityAfter
      })),
    distortionCodes: form.value.distortionCodes,
    aiSuggested: detectResult.value?.items.some((d) =>
      form.value.distortionCodes.includes(d.code)
    )
  }

  if (editingId.value) {
    const saved = await thoughtApi.update(editingId.value, payload)
    return saved.id
  }
  const saved = await thoughtApi.create(payload)
  editingId.value = saved.id
  return saved.id
}

/**
 * 请 AI 看看这段自动思维可能属于哪种扭曲（FR-20）。
 *
 * 结果不自动勾选，只是列出来。原因：自动勾选等于替用户做了判断，
 * 而让人接受「你在以偏概全」这件事，需要他自己点一下才成立。
 *
 * 会先把记录存下来再分析——分析结果要落回这条记录（aiSuggested、扭曲标签），
 * 没有 id 就没有能落回去的地方，结果只能停留在屏幕上这一次。
 */
async function detectDistortion() {
  const text = form.value.autoThought.trim()
  if (!text) {
    ElMessage.warning('先写下当时脑子里冒出的那句话')
    return
  }
  detecting.value = true
  detectResult.value = null
  try {
    const id = await persist()
    detectResult.value = await thoughtApi.analyze(id)
    await loadRecords()
  } catch {
    // 请求层的拦截器已经弹过提示了。这里不清空已有结果，
    // 让用户还能看到上一次的判断
  } finally {
    detecting.value = false
  }
}

function acceptSuggestion(code: string) {
  if (!form.value.distortionCodes.includes(code)) {
    form.value.distortionCodes.push(code)
  }
}

/** 把 AI 给的替代表述采纳进第 7 栏，用户仍可继续改 */
function applyAlternative() {
  const a = detectResult.value?.alternative
  if (a) form.value.alternative = a
}

/** 采纳「反对证据方向」作为第 5 栏的写作提示，不直接写入内容 */
const evidenceHints = computed(() => detectResult.value?.evidenceDirections ?? [])

async function save() {
  if (!canSave.value) {
    ElMessage.warning('第 1 栏和第 2 栏填一个就能存，两个都空就没有可检验的对象')
    return
  }
  saving.value = true
  try {
    const wasEditing = editingId.value !== null
    await persist()
    ElMessage.success(wasEditing ? '已更新' : '已保存。可以随时回来接着写')
    resetForm()
    await loadRecords()
  } finally {
    saving.value = false
  }
}

function resetForm() {
  editingId.value = null
  detectResult.value = null
  form.value = {
    situation: '',
    autoThought: '',
    evidenceFor: '',
    evidenceAgainst: '',
    alternative: '',
    outcome: '',
    emotions: [],
    distortionCodes: []
  }
}

function edit(r: ThoughtRecordVO) {
  editingId.value = r.id
  detectResult.value = null
  form.value = {
    situation: r.situation ?? '',
    autoThought: r.autoThought ?? '',
    evidenceFor: r.evidenceFor ?? '',
    evidenceAgainst: r.evidenceAgainst ?? '',
    alternative: r.alternative ?? '',
    outcome: r.outcome ?? '',
    emotions: (r.emotions ?? []).map((e: ThoughtEmotion) => ({
      name: e.name,
      intensity: e.intensity ?? 60,
      intensityAfter: e.intensityAfter ?? null
    })),
    distortionCodes: (r.distortions ?? []).map((d) => d.code)
  }
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

async function remove(r: ThoughtRecordVO) {
  await ElMessageBox.confirm(
    '这条记录会被删除。它写了你当时的想法，删掉之后找不回来。',
    '确认删除',
    { confirmButtonText: '删除', cancelButtonText: '留着', type: 'warning' }
  )
  await thoughtApi.remove(r.id)
  ElMessage.success('已删除')
  if (editingId.value === r.id) resetForm()
  await loadRecords()
}

async function loadRecords() {
  loading.value = true
  try {
    const page = await thoughtApi.page(1, 20)
    records.value = page.items
  } finally {
    loading.value = false
  }
}

/** 摘要：列表里只看得到自动思维那句话，点开才看全部 */
function summarise(text: string | undefined, max = 40) {
  if (!text) return '（未填写）'
  const t = text.trim()
  return t.length > max ? t.slice(0, max) + '…' : t
}

function formatTime(iso: string) {
  if (!iso) return ''
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return iso
  const pad = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}`
}

onMounted(async () => {
  const [tags] = await Promise.all([thoughtApi.distortions(), loadRecords()])
  distortions.value = tags
})
</script>

<template>
  <div class="thought">
    <header class="head">
      <h1>七栏思维记录</h1>
      <p class="sub">
        把「发生了什么事 → 我怎么想 → 还有什么可能」写下来。
        <strong>第 1 栏和第 3 栏填一个就能存</strong>，写到哪里都可以先放下。
      </p>
      <div class="progress" :class="{ full: filledCount === 7 }">
        <span class="progress-num">{{ filledCount }}/7</span>
        <span class="progress-bar">
          <i :style="{ width: (filledCount / 7) * 100 + '%' }" />
        </span>
      </div>
    </header>

    <div class="layout">
      <!-- 主体：七栏 -->
      <section class="form">
        <!-- 1 情境 -->
        <div class="col">
          <div class="col-head">
            <span class="no">1</span>
            <div>
              <h2>发生了什么事</h2>
              <p class="hint">只写事实。「他没回消息」是事实，「他无视我」已经是在解读了</p>
            </div>
          </div>
          <el-input
            v-model="form.situation"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            placeholder="例如：下午给他发消息，到晚上十点都没收到回复"
          />
        </div>

        <!-- 2 情绪 -->
        <div class="col">
          <div class="col-head">
            <span class="no">2</span>
            <div>
              <h2>当时的情绪</h2>
              <p class="hint">给了强度，后面才能比较「想完之后」有没有变化</p>
            </div>
          </div>
          <div class="presets">
            <button
              v-for="p in EMOTION_PRESETS"
              :key="p"
              type="button"
              class="preset"
              @click="addEmotion(p)"
            >
              {{ p }}
            </button>
            <button type="button" class="preset add" @click="addEmotion()">
              <el-icon><Plus /></el-icon> 自己填
            </button>
          </div>
          <div v-if="form.emotions.length" class="emotions">
            <div v-for="(e, i) in form.emotions" :key="i" class="emotion-row">
              <el-input v-model="e.name" placeholder="情绪" maxlength="32" class="e-name" />
              <el-slider
                v-model="e.intensity"
                :min="0"
                :max="100"
                :step="5"
                :show-tooltip="false"
                class="e-slider"
              />
              <span class="e-val">{{ e.intensity }}</span>
              <button type="button" class="e-del" @click="removeEmotion(i)">
                <el-icon><Delete /></el-icon>
              </button>
            </div>
          </div>
          <p v-else class="empty-hint">还没有情绪。点上面的词，或者自己填一个。</p>
        </div>

        <!-- 3 自动思维 -->
        <div class="col">
          <div class="col-head">
            <span class="no">3</span>
            <div>
              <h2>脑子里冒出的那句话</h2>
              <p class="hint">原话，越糙越好。不要润色成「合理」的说法——后面要检验的就是它</p>
            </div>
          </div>
          <el-input
            v-model="form.autoThought"
            type="textarea"
            :rows="3"
            maxlength="1000"
            show-word-limit
            placeholder="例如：他根本不在乎我，我对他来说什么都不是"
          />

          <div class="detect">
            <el-button
              :icon="MagicStick"
              :loading="detecting"
              size="small"
              @click="detectDistortion"
            >
              看看属于哪种扭曲
            </el-button>
            <span class="detect-note">不调模型也能用，断网时走本地规则</span>
          </div>

          <div v-if="detectResult" class="detect-result">
            <p v-if="detectResult.notice" class="degraded">
              {{ detectResult.notice }}
            </p>
            <template v-if="detectResult.items.length">
              <div v-for="d in detectResult.items" :key="d.code" class="suggest">
                <div class="suggest-main">
                  <strong>{{ d.name }}</strong>
                  <span class="reason">{{ d.reason }}</span>
                </div>
                <el-button
                  v-if="!isChecked(d.code)"
                  size="small"
                  text
                  type="primary"
                  @click="acceptSuggestion(d.code)"
                >
                  算一个
                </el-button>
                <span v-else class="accepted"><el-icon><Check /></el-icon> 已勾选</span>
              </div>
            </template>
            <p v-else class="degraded">
              没看出明显的扭曲。这也正常——不是每句话都有。
            </p>

            <p v-if="detectResult.feedback" class="feedback">{{ detectResult.feedback }}</p>

            <div v-if="detectResult.alternative" class="alt-box">
              <span class="alt-label">可以这样换个说法</span>
              <p class="alt-text">{{ detectResult.alternative }}</p>
              <el-button size="small" text type="primary" @click="applyAlternative">
                用这句填第 6 栏
              </el-button>
            </div>

            <div v-if="evidenceHints.length" class="hints-box">
              <span class="alt-label">第 5 栏可以从这些方向想</span>
              <ul class="hints">
                <li v-for="(h, i) in evidenceHints" :key="i">{{ h }}</li>
              </ul>
            </div>

            <p class="suggest-foot">
              这只是建议，{{ detectResult.source === 'AI' ? '由模型给出' : '由本地关键词规则给出' }}。
              觉得不对就不勾，也可以勾它没提到的。
            </p>
          </div>
        </div>

        <!-- 4 支持证据 -->
        <div class="col">
          <div class="col-head">
            <span class="no">4</span>
            <div>
              <h2>支持这个想法的事实</h2>
              <p class="hint">真的能拿出来的证据。这一栏通常最好写——因为脑子里已经在循环播放了</p>
            </div>
          </div>
          <el-input
            v-model="form.evidenceFor"
            type="textarea"
            :rows="2"
            maxlength="1000"
            show-word-limit
            placeholder="例如：他上次也是隔了两天才回"
          />
        </div>

        <!-- 5 反对证据 -->
        <div class="col">
          <div class="col-head">
            <span class="no">5</span>
            <div>
              <h2>不支持这个想法的事实</h2>
              <p class="hint">这一栏最难写，也最有价值。写不出来就先空着，明天再补</p>
            </div>
          </div>
          <el-input
            v-model="form.evidenceAgainst"
            type="textarea"
            :rows="2"
            maxlength="1000"
            show-word-limit
            placeholder="例如：上周他主动约我吃饭；他最近在赶项目，之前也提过会很忙"
          />
        </div>

        <!-- 6 替代想法 -->
        <div class="col">
          <div class="col-head">
            <span class="no">6</span>
            <div>
              <h2>一个更准确的说法</h2>
              <p class="hint">不是「往好处想」，是「考虑到两边的证据，更站得住的说法」</p>
            </div>
          </div>
          <el-input
            v-model="form.alternative"
            type="textarea"
            :rows="2"
            maxlength="1000"
            show-word-limit
            placeholder="例如：他可能在忙，也可能确实没那么在意。现在还不知道，但我不是「什么都不是」"
          />
        </div>

        <!-- 7 结果 -->
        <div class="col">
          <div class="col-head">
            <span class="no">7</span>
            <div>
              <h2>现在感觉怎么样</h2>
              <p class="hint">和第 2 栏比一比。哪怕只松了一点，也值得记下来</p>
            </div>
          </div>
          <el-input
            v-model="form.outcome"
            type="textarea"
            :rows="2"
            maxlength="1000"
            show-word-limit
            placeholder="例如：还是有点堵，但没有刚才那么慌了"
          />

          <!--
            练习后强度：需求书 FR-19 要求「情绪前后强度」。
            留空表示还没测，不是 0 分——填 0 会让「下降了 60」变成一个假的战果。
          -->
          <div v-if="form.emotions.length" class="after-box">
            <p class="after-title">同几种情绪，现在还有多强？不想填就空着</p>
            <div v-for="(e, i) in form.emotions" :key="'a' + i" class="after-row">
              <span class="after-name">{{ e.name || '未命名' }}</span>
              <span class="after-before">{{ e.intensity }}</span>
              <span class="after-arrow">→</span>
              <el-input-number
                v-model="e.intensityAfter"
                :min="0"
                :max="100"
                :step="5"
                size="small"
                controls-position="right"
                class="after-input"
              />
              <span
                v-if="e.intensityAfter != null && e.intensityAfter < e.intensity"
                class="after-drop"
              >
                −{{ e.intensity - e.intensityAfter }}
              </span>
            </div>
          </div>
        </div>

        <div class="actions">
          <el-button type="primary" :loading="saving" :disabled="!canSave" @click="save">
            {{ editingId ? '保存修改' : '保存这份记录' }}
          </el-button>
          <el-button v-if="editingId" text @click="resetForm">取消编辑</el-button>
          <span class="actions-note">存下来就能随时回来接着写，不用一次写完</span>
        </div>
      </section>

      <!-- 侧栏：扭曲标签 -->
      <aside class="side">
        <h2>认知扭曲</h2>
        <p class="side-hint">
          这些不是「性格缺陷」，是人在难受时几乎都会出现的思维习惯。
          勾上只是为了让下次更容易认出来。
        </p>
        <div class="tags">
          <button
            v-for="d in distortions"
            :key="d.code"
            type="button"
            class="tag"
            :class="{ on: isChecked(d.code) }"
            @click="toggleDistortion(d.code)"
          >
            <span class="tag-name">{{ d.name }}</span>
            <span class="tag-def">{{ d.definition }}</span>
          </button>
        </div>
        <p v-if="!distortions.length" class="empty-hint">标签加载中…</p>
      </aside>
    </div>

    <!-- 历史 -->
    <section class="history">
      <div class="history-head">
        <h2>之前的记录</h2>
        <span class="count" v-if="records.length">共 {{ records.length }} 条</span>
      </div>

      <p v-if="!loading && !records.length" class="empty-hint">
        还没有记录。第一次写不用写完整，把第 1 栏和第 3 栏填上就算开始了。
      </p>

      <div class="cards">
        <article v-for="r in records" :key="r.id" class="card">
          <div class="card-top">
            <span class="when">{{ formatTime(r.createdAt) }}</span>
            <span class="filled">{{ r.filledCount }}/7 栏</span>
            <span v-if="r.aiSuggested" class="ai-flag">有 AI 建议</span>
          </div>

          <p class="card-situation">{{ summarise(r.situation, 60) }}</p>
          <p class="card-thought">「{{ summarise(r.autoThought, 60) }}」</p>

          <div class="card-meta">
            <span v-for="e in r.emotions" :key="e.name" class="chip emotion">
              {{ e.name }}<i v-if="e.intensity != null">{{ e.intensity }}</i>
            </span>
            <span v-for="d in r.distortions" :key="d.code" class="chip distortion">
              {{ d.name }}
            </span>
          </div>

          <div class="card-actions">
            <el-button size="small" text type="primary" @click="edit(r)">接着写</el-button>
            <el-button size="small" text @click="remove(r)">删除</el-button>
          </div>
        </article>
      </div>
    </section>
  </div>
</template>

<style scoped>
.thought {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-4);
  max-width: 1120px;
}

/* ---------- 头部 ---------- */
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

.progress {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  margin-top: var(--tide-space-3);
}

.progress-num {
  font-size: var(--tide-font-sm);
  font-weight: 600;
  color: var(--tide-text-muted);
  font-variant-numeric: tabular-nums;
  min-width: 34px;
}

.progress.full .progress-num {
  color: var(--tide-success);
}

.progress-bar {
  flex: 1;
  max-width: 240px;
  height: 4px;
  border-radius: 2px;
  background: var(--tide-border);
  overflow: hidden;
}

.progress-bar i {
  display: block;
  height: 100%;
  background: var(--tide-primary);
  border-radius: 2px;
  transition: width 0.35s ease;
}

.progress.full .progress-bar i {
  background: var(--tide-success);
}

/* ---------- 布局 ---------- */
.layout {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 300px;
  gap: var(--tide-space-4);
  align-items: start;
}

@media (max-width: 900px) {
  .layout {
    grid-template-columns: 1fr;
  }
}

.form {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-3);
}

/* 每一栏是一张卡。编号用等宽数字，让七栏读起来有顺序感 */
.col {
  padding: var(--tide-space-3) var(--tide-space-4) var(--tide-space-4);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.col-head {
  display: flex;
  gap: var(--tide-space-3);
  margin-bottom: var(--tide-space-3);
}

.no {
  flex-shrink: 0;
  width: 24px;
  height: 24px;
  margin-top: 1px;
  border-radius: 50%;
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
  color: var(--tide-primary);
  font-size: 12px;
  font-weight: 700;
  line-height: 24px;
  text-align: center;
  font-variant-numeric: tabular-nums;
}

.col-head h2 {
  margin: 0 0 4px;
  font-size: var(--tide-font-base);
  font-weight: 600;
}

.hint {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.6;
  color: var(--tide-text-muted);
}

/* ---------- 情绪 ---------- */
.presets {
  display: flex;
  flex-wrap: wrap;
  gap: var(--tide-space-2);
  margin-bottom: var(--tide-space-3);
}

.preset {
  padding: 4px 12px;
  border: 1px solid var(--tide-border);
  border-radius: 999px;
  background: transparent;
  color: var(--tide-text);
  font-size: var(--tide-font-sm);
  cursor: pointer;
  transition: all 0.18s ease;
}

.preset:hover {
  border-color: var(--tide-primary);
  color: var(--tide-primary);
}

.preset.add {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  color: var(--tide-text-muted);
  border-style: dashed;
}

.emotions {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
}

.emotion-row {
  display: grid;
  grid-template-columns: 120px minmax(0, 1fr) 34px 24px;
  align-items: center;
  gap: var(--tide-space-2);
}

.e-slider {
  min-width: 0;
}

.e-val {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
  font-variant-numeric: tabular-nums;
  text-align: right;
}

.e-del {
  border: none;
  background: transparent;
  color: var(--tide-text-muted);
  cursor: pointer;
  padding: 2px;
  line-height: 1;
}

.e-del:hover {
  color: var(--tide-danger);
}

/* ---------- 扭曲识别 ---------- */
.detect {
  display: flex;
  align-items: center;
  gap: var(--tide-space-3);
  margin-top: var(--tide-space-3);
}

.detect-note {
  font-size: 12px;
  color: var(--tide-text-muted);
}

.detect-result {
  margin-top: var(--tide-space-3);
  padding: var(--tide-space-3);
  border-radius: var(--tide-radius-sm);
  background: color-mix(in srgb, var(--tide-primary) 5%, transparent);
  border: 1px solid color-mix(in srgb, var(--tide-primary) 18%, transparent);
}

.degraded {
  margin: 0 0 var(--tide-space-2);
  font-size: 12px;
  color: var(--tide-warn);
}

.suggest {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--tide-space-3);
  padding: var(--tide-space-2) 0;
  border-bottom: 1px dashed color-mix(in srgb, var(--tide-primary) 15%, transparent);
}

.suggest:last-of-type {
  border-bottom: none;
}

.suggest-main {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-width: 0;
}

.suggest-main strong {
  font-size: var(--tide-font-sm);
}

.reason {
  font-size: 12px;
  line-height: 1.6;
  color: var(--tide-text-muted);
}

.accepted {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  flex-shrink: 0;
  font-size: 12px;
  color: var(--tide-success);
}

.suggest-foot {
  margin: var(--tide-space-2) 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--tide-text-muted);
}

/* ---------- 操作 ---------- */
.actions {
  display: flex;
  align-items: center;
  gap: var(--tide-space-3);
  padding-top: var(--tide-space-2);
}

.actions-note {
  font-size: 12px;
  color: var(--tide-text-muted);
}

/* ---------- 侧栏 ---------- */
.side {
  position: sticky;
  top: var(--tide-space-3);
  padding: var(--tide-space-3) var(--tide-space-4) var(--tide-space-4);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.side h2 {
  margin: 0 0 6px;
  font-size: var(--tide-font-base);
}

.side-hint {
  margin: 0 0 var(--tide-space-3);
  font-size: 12px;
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.tags {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
}

.tag {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: var(--tide-space-2) 10px;
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-sm);
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: all 0.18s ease;
}

.tag:hover {
  border-color: var(--tide-primary);
}

.tag.on {
  border-color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 9%, transparent);
}

.tag-name {
  font-size: var(--tide-font-sm);
  font-weight: 600;
  color: var(--tide-text);
}

.tag.on .tag-name {
  color: var(--tide-primary);
}

.tag-def {
  font-size: 11px;
  line-height: 1.55;
  color: var(--tide-text-muted);
}

/* ---------- 历史 ---------- */
.history-head {
  display: flex;
  align-items: baseline;
  gap: var(--tide-space-3);
  margin-bottom: var(--tide-space-3);
}

.history-head h2 {
  margin: 0;
  font-size: var(--tide-font-lg);
}

.count {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.cards {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: var(--tide-space-3);
}

.card {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.card-top {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  font-size: 12px;
  color: var(--tide-text-muted);
}

.filled {
  padding: 0 6px;
  border-radius: 999px;
  background: var(--tide-bg);
  font-variant-numeric: tabular-nums;
}

.ai-flag {
  margin-left: auto;
  color: var(--tide-info);
}

.card-situation {
  margin: 0;
  font-size: 12px;
  line-height: 1.6;
  color: var(--tide-text-muted);
}

/* 自动思维用引号和稍重的字重——这是整份记录的主角 */
.card-thought {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.6;
  color: var(--tide-text);
}

.card-meta {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.chip {
  padding: 1px 8px;
  border-radius: 999px;
  font-size: 11px;
  line-height: 1.7;
}

.chip.emotion {
  background: color-mix(in srgb, var(--tide-accent) 14%, transparent);
  color: color-mix(in srgb, var(--tide-accent) 70%, var(--tide-text));
}

.chip.emotion i {
  margin-left: 3px;
  font-style: normal;
  opacity: 0.7;
  font-variant-numeric: tabular-nums;
}

.chip.distortion {
  background: color-mix(in srgb, var(--tide-warn) 14%, transparent);
  color: color-mix(in srgb, var(--tide-warn) 75%, var(--tide-text));
}

.card-actions {
  display: flex;
  gap: var(--tide-space-2);
  margin-top: auto;
}

.empty-hint {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.7;
  color: var(--tide-text-muted);
}

/* ---------- AI 反馈与替代表述（FR-20 输出） ---------- */
.feedback {
  margin: var(--tide-space-3) 0 0;
  padding: var(--tide-space-3);
  border-radius: var(--tide-radius-sm);
  background: color-mix(in srgb, var(--tide-primary) 7%, transparent);
  font-size: var(--tide-font-sm);
  line-height: 1.75;
}

.alt-box,
.hints-box {
  margin-top: var(--tide-space-3);
  padding: var(--tide-space-3);
  border: 1px dashed color-mix(in srgb, var(--tide-primary) 35%, transparent);
  border-radius: var(--tide-radius-sm);
}

.alt-label {
  display: block;
  font-size: 12px;
  letter-spacing: 0.04em;
  color: var(--tide-text-muted);
  margin-bottom: 6px;
}

.alt-text {
  margin: 0 0 6px;
  font-size: var(--tide-font-sm);
  line-height: 1.75;
}

.hints {
  margin: 0;
  padding-left: 18px;
  font-size: var(--tide-font-sm);
  line-height: 1.8;
}

/* ---------- 练习后强度（FR-19 情绪前后强度） ---------- */
.after-box {
  margin-top: var(--tide-space-3);
  padding-top: var(--tide-space-3);
  border-top: 1px dashed var(--tide-border);
}

.after-title {
  margin: 0 0 var(--tide-space-2);
  font-size: 12px;
  color: var(--tide-text-muted);
}

.after-row {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  padding: 4px 0;
}

.after-name {
  flex: 1;
  min-width: 0;
  font-size: var(--tide-font-sm);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.after-before {
  font-variant-numeric: tabular-nums;
  color: var(--tide-text-muted);
  font-size: var(--tide-font-sm);
}

.after-arrow {
  color: var(--tide-text-muted);
}

.after-input {
  width: 92px;
}

.after-drop {
  font-size: 12px;
  color: var(--tide-success);
  font-variant-numeric: tabular-nums;
}
</style>
