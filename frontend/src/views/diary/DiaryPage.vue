<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { ArrowLeft, Plus, Delete, Picture } from '@element-plus/icons-vue'
import { diaryApi, type DiarySummary, type DiaryDetail, type EditorConfig } from '@/api'

/**
 * DIY 日记（FR-13）。
 *
 * 【几个刻意的决定】
 *
 * 1 **草稿是常态，不是失败**
 *   需求书要求「每 30 秒自动保存草稿」。所以打开编辑器就立刻建一份草稿，
 *   用户关掉浏览器也不会丢。草稿区与已完成区在列表里分开，
 *   但草稿不会因为「没写完」被看不起——写一半本来就是常见的状态。
 *
 * 2 **存的是 HTML，但只有白名单里的标签能活下来**
 *   后端用 jsoup 白名单过滤（p/br/strong/em/u/s/h1-h3/ul/ol/li/blockquote/hr/span）。
 *   所以工具栏只提供这些能力——提供加粗按钮却存不下加粗，是最差的一种体验。
 *
 * 3 **正文用 contenteditable 而不是引富文本库**
 *   引一个编辑器库要几十 KB 和一套主题覆盖，而这里只需要「粗体、斜体、列表、引用」。
 *   execCommand 虽然被标了 deprecated，但四大内核都还在支持，且行为可预期。
 *
 * 4 **背景是 10 种纸张预设，不是自由取色**
 *   自由取色的结果是每篇日记都不一样，几个月后翻回来像进了别人的笔记本。
 *   预设才有「这是我的本子」的感觉——这和主题是两回事。
 */

type View = 'list' | 'edit'

const view = ref<View>('list')
const loading = ref(false)
const saving = ref(false)

const list = ref<DiarySummary[]>([])
const status = ref<'PUBLISHED' | 'DRAFT'>('PUBLISHED')
const total = ref(0)

const config = ref<EditorConfig | null>(null)
const detail = ref<DiaryDetail | null>(null)

/** 编辑器本地状态。正文以 HTML 字符串存，与后端一致 */
const form = ref({
  title: '',
  content: '',
  entryDate: todayKey(),
  background: 'plain',
  moodRecordId: null as number | null
})

/** 自动保存状态提示。用户需要知道「刚才那些字有没有被存下来」 */
const saveState = ref<'idle' | 'saving' | 'saved' | 'failed'>('idle')
const lastSavedAt = ref('')

const editorEl = ref<HTMLElement | null>(null)
const emojiOpen = ref(false)

const wordCount = computed(() => plainText(form.value.content).replace(/\s/g, '').length)

const canPublish = computed(() => form.value.content.trim() !== '' || form.value.title.trim() !== '')

function todayKey() {
  const d = new Date()
  const pad = (n: number) => String(n).padStart(2, '0')
  // 不能用 toISOString：它返回 UTC，东八区 00:00~08:00 会算成昨天
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`
}

/** 剥标签取纯文本，用于字数与摘要 */
function plainText(html: string) {
  if (!html) return ''
  return html
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(/<\/(p|div|li|h[1-3]|blockquote)>/gi, '\n')
    .replace(/<[^>]+>/g, '')
    .replace(/&nbsp;/g, ' ')
    .replace(/&amp;/g, '&')
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .trim()
}

async function loadList() {
  loading.value = true
  try {
    const page = await diaryApi.page(status.value, 1, 50)
    list.value = page.items
    total.value = page.total
  } finally {
    loading.value = false
  }
}

async function switchStatus(s: 'PUBLISHED' | 'DRAFT') {
  if (status.value === s) return
  status.value = s
  await loadList()
}

/**
 * 新建：先落一份空草稿。
 *
 * 为什么不在本地攒着、等用户点保存才创建：需求书要求「每 30 秒自动保存」，
 * 没有 id 就没有能保存的地方。先建草稿让后续每一次自动保存都只是 PUT，
 * 也避免了「保存时才发现标题重复」这类问题。
 */
async function createNew() {
  loading.value = true
  try {
    if (!config.value) config.value = await diaryApi.editorConfig()
    const d = await diaryApi.create({
      content: '',
      entryDate: todayKey(),
      background: 'plain',
      status: 'DRAFT'
    })
    openEditor(d)
  } finally {
    loading.value = false
  }
}

async function openExisting(s: DiarySummary) {
  loading.value = true
  try {
    if (!config.value) config.value = await diaryApi.editorConfig()
    const d = await diaryApi.detail(s.id)
    openEditor(d)
  } finally {
    loading.value = false
  }
}

function openEditor(d: DiaryDetail) {
  detail.value = d
  form.value = {
    title: d.title ?? '',
    content: d.content ?? '',
    entryDate: d.entryDate ?? todayKey(),
    background: d.background ?? 'plain',
    moodRecordId: d.moodRecordId ?? null
  }
  saveState.value = 'idle'
  lastSavedAt.value = (d.draftSavedAt ?? '').slice(11, 16)
  view.value = 'edit'
  nextTick(() => {
    if (editorEl.value) editorEl.value.innerHTML = form.value.content
  })
  startAutoSave()
}

/** 把编辑器里的内容同步回 form（不触发重渲染，否则光标会跳） */
function syncFromEditor() {
  if (editorEl.value) form.value.content = editorEl.value.innerHTML
}

/**
 * 执行一个编辑命令。
 *
 * 必须先 focus 再 execCommand，否则命令作用在按钮上而不是正文里——
 * 表现是「点了加粗，光标所在的那段没变粗」。
 */
function exec(cmd: string, value?: string) {
  editorEl.value?.focus()
  document.execCommand(cmd, false, value)
  syncFromEditor()
}

function insertEmoji(e: string) {
  editorEl.value?.focus()
  document.execCommand('insertText', false, e)
  syncFromEditor()
  emojiOpen.value = false
}

async function save(publish: boolean) {
  if (!detail.value) return
  syncFromEditor()

  if (publish && !canPublish.value) {
    ElMessage.warning('写点什么再完成吧，空的一篇留着也只是空草稿')
    return
  }

  saving.value = true
  saveState.value = 'saving'
  try {
    const saved = await diaryApi.update(detail.value.id, {
      title: form.value.title.trim() || undefined,
      content: form.value.content,
      entryDate: form.value.entryDate,
      background: form.value.background,
      status: publish ? 'PUBLISHED' : 'DRAFT',
      moodRecordId: form.value.moodRecordId ?? undefined
    })
    detail.value = saved
    saveState.value = 'saved'
    lastSavedAt.value = new Date().toTimeString().slice(0, 5)
    if (publish) {
      ElMessage.success('已保存')
      await backToList()
    }
  } catch {
    saveState.value = 'failed'
  } finally {
    saving.value = false
  }
}

/** 自动保存：需求书要 30 秒一次；另外在切走页面前补一次 */
let autoTimer: ReturnType<typeof setInterval> | null = null

function startAutoSave() {
  stopAutoSave()
  autoTimer = setInterval(() => {
    if (view.value !== 'edit') return
    if (detail.value?.status === 'PUBLISHED') return
    if (!form.value.content && !form.value.title) return
    void save(false)
  }, 30_000)
}

function stopAutoSave() {
  if (autoTimer) {
    clearInterval(autoTimer)
    autoTimer = null
  }
}

async function backToList() {
  // 离开前补存一次，避免最后 30 秒内写的内容丢掉
  if (detail.value && detail.value.status !== 'PUBLISHED' && canPublish.value) {
    try {
      await save(false)
    } catch {
      // 存不下也让用户走，卡片上还在
    }
  }
  stopAutoSave()
  view.value = 'list'
  detail.value = null
  await loadList()
}

async function remove(s: DiarySummary) {
  await ElMessageBox.confirm('这篇会连同草稿一起删掉，找不回来。', '确认删除', {
    confirmButtonText: '删除',
    cancelButtonText: '留着',
    type: 'warning'
  })
  await diaryApi.remove(s.id)
  ElMessage.success('已删除')
  await loadList()
}

/** 纸张背景：只改视觉，不影响内容 */
function bgStyle(key: string) {
  switch (key) {
    case 'warm':
      return { background: '#fbf6e9' }
    case 'grid':
      return {
        background:
          'repeating-linear-gradient(#fff 0 23px, #e8eef3 23px 24px), repeating-linear-gradient(90deg, transparent 0 23px, #e8eef3 23px 24px)'
      }
    case 'lines':
      return { background: 'repeating-linear-gradient(#fff 0 27px, #e3e9ef 27px 28px)' }
    case 'kraft':
      return { background: '#efe3cc' }
    case 'ocean':
      return { background: 'linear-gradient(180deg, #eaf3f7, #d9e9f0)' }
    case 'forest':
      return { background: 'linear-gradient(180deg, #eef3ea, #dde8d7)' }
    case 'dusk':
      return { background: 'linear-gradient(180deg, #f1edf7, #e2dcf0)' }
    case 'dawn':
      return { background: 'linear-gradient(180deg, #fdf0f1, #f7e2e6)' }
    case 'night':
      return { background: '#2c313c', color: '#e6e8ee' }
    default:
      return { background: '#fff' }
  }
}

function fmtDate(d: string) {
  return d ?? ''
}

onMounted(loadList)
onBeforeUnmount(stopAutoSave)
</script>

<template>
  <div class="diary">
    <!-- ============ 列表 ============ -->
    <template v-if="view === 'list'">
      <header class="head">
        <div>
          <h1>日记</h1>
          <p class="sub">想写什么写什么。不想发出去就存着，没人会看到。</p>
        </div>
        <el-button type="primary" :icon="Plus" :loading="loading" @click="createNew">
          写一篇
        </el-button>
      </header>

      <div class="tabs">
        <button
          type="button"
          class="tab"
          :class="{ on: status === 'PUBLISHED' }"
          @click="switchStatus('PUBLISHED')"
        >
          已保存
        </button>
        <button
          type="button"
          class="tab"
          :class="{ on: status === 'DRAFT' }"
          @click="switchStatus('DRAFT')"
        >
          草稿
        </button>
        <span class="count" v-if="total">共 {{ total }} 篇</span>
      </div>

      <p v-if="!loading && !list.length" class="empty">
        {{
          status === 'PUBLISHED'
            ? '还没有日记。第一次写不用写长，三句话也够。'
            : '没有未完成的草稿。'
        }}
      </p>

      <div class="cards">
        <article v-for="d in list" :key="d.id" class="card" @click="openExisting(d)">
          <span class="stripe" :style="{ background: d.moodColorHex ?? 'var(--tide-border)' }" />
          <div class="card-body">
            <div class="card-top">
              <span class="date">{{ fmtDate(d.entryDate) }}</span>
              <span v-if="d.moodColorName" class="mood">{{ d.moodColorName }}</span>
            </div>
            <h3>{{ d.title || '（无标题）' }}</h3>
            <p class="excerpt">{{ d.excerpt || '还没写内容' }}</p>
            <div class="card-foot">
              <span>{{ d.wordCount ?? 0 }} 字</span>
              <span v-if="d.draftSavedAt">上次编辑 {{ d.draftSavedAt.slice(11, 16) }}</span>
              <button type="button" class="del" @click.stop="remove(d)">
                <el-icon><Delete /></el-icon>
              </button>
            </div>
          </div>
        </article>
      </div>
    </template>

    <!-- ============ 编辑器 ============ -->
    <template v-else-if="view === 'edit' && detail">
      <header class="edit-head">
        <button class="back" type="button" @click="backToList">
          <el-icon><ArrowLeft /></el-icon> 返回
        </button>
        <div class="head-right">
          <span class="save-state" :class="saveState">
            <template v-if="saveState === 'saving'">保存中…</template>
            <template v-else-if="saveState === 'saved'">已自动保存 {{ lastSavedAt }}</template>
            <template v-else-if="saveState === 'failed'">保存失败，稍后重试</template>
            <template v-else-if="lastSavedAt">上次保存 {{ lastSavedAt }}</template>
            <template v-else>草稿会自动保存</template>
          </span>
          <el-button :loading="saving" @click="save(false)">存草稿</el-button>
          <el-button type="primary" :loading="saving" @click="save(true)">
            {{ detail.status === 'PUBLISHED' ? '保存修改' : '完成这篇' }}
          </el-button>
        </div>
      </header>

      <!-- 纸张：背景只影响这张纸，不影响整个页面 -->
      <div class="paper" :style="bgStyle(form.background)">
        <div class="paper-meta">
          <el-date-picker
            v-model="form.entryDate"
            type="date"
            size="small"
            value-format="YYYY-MM-DD"
            :clearable="false"
            class="date-pick"
          />
          <span class="word-count">{{ wordCount }} 字</span>
        </div>

        <input v-model="form.title" class="title-input" placeholder="标题（可以不写）" maxlength="128" />

        <!-- 工具栏。只提供白名单里存得下的格式 -->
        <div class="toolbar">
          <button type="button" title="粗体" @click="exec('bold')"><b>B</b></button>
          <button type="button" title="斜体" @click="exec('italic')"><i>I</i></button>
          <button type="button" title="下划线" @click="exec('underline')"><u>U</u></button>
          <button type="button" title="删除线" @click="exec('strikeThrough')"><s>S</s></button>
          <span class="sep" />
          <button type="button" title="小标题" @click="exec('formatBlock', 'h2')">H</button>
          <button type="button" title="无序列表" @click="exec('insertUnorderedList')">•</button>
          <button type="button" title="有序列表" @click="exec('insertOrderedList')">1.</button>
          <button type="button" title="引用" @click="exec('formatBlock', 'blockquote')">❝</button>
          <button type="button" title="分隔线" @click="exec('insertHorizontalRule')">—</button>
          <span class="sep" />
          <button type="button" title="表情" @click="emojiOpen = !emojiOpen">🙂</button>
          <button type="button" title="清除格式" @click="exec('removeFormat')">Tx</button>
        </div>

        <!-- 表情面板：需求书 FR-13 要求可插入表情 -->
        <div v-if="emojiOpen && config" class="emoji-panel">
          <div v-for="g in config.emojis" :key="g.name" class="emoji-group">
            <span class="emoji-label">{{ g.name }}</span>
            <button
              v-for="(e, i) in g.items"
              :key="i"
              type="button"
              class="emoji"
              @click="insertEmoji(e)"
            >
              {{ e }}
            </button>
          </div>
        </div>

        <!-- 正文。contenteditable 的初始内容由 openEditor 直接写 innerHTML -->
        <div
          ref="editorEl"
          class="editor"
          contenteditable="true"
          role="textbox"
          aria-multiline="true"
          data-placeholder="今天发生了什么…"
          @input="syncFromEditor"
          @blur="syncFromEditor"
        />

        <!-- 关联当天心情：有关联时用那天的颜色做一个小标记 -->
        <div v-if="form.moodRecordId" class="mood-linked">
          已关联当天的心情记录
          <span v-if="detail.moodColorName" class="mood-chip">
            {{ detail.moodColorName }}
          </span>
        </div>
      </div>

      <!-- 背景选择 -->
      <div v-if="config" class="bg-picker">
        <span class="bg-label"><el-icon><Picture /></el-icon> 纸张</span>
        <button
          v-for="b in config.backgrounds"
          :key="b.key"
          type="button"
          class="bg-item"
          :class="{ on: form.background === b.key }"
          :style="bgStyle(b.key)"
          :title="b.label"
          @click="form.background = b.key"
        >
          <span>{{ b.label }}</span>
        </button>
      </div>
    </template>
  </div>
</template>

<style scoped>
.diary {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-4);
  max-width: 900px;
}

/* ---------- 列表 ---------- */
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
  color: var(--tide-text-muted);
  line-height: 1.7;
}

.tabs {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  border-bottom: 1px solid var(--tide-border);
  padding-bottom: 8px;
}

.tab {
  padding: 4px 12px;
  border: none;
  border-radius: 999px;
  background: transparent;
  cursor: pointer;
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.tab.on {
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
  color: var(--tide-primary);
}

.count {
  margin-left: auto;
  font-size: 12px;
  color: var(--tide-text-muted);
}

.cards {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
  gap: var(--tide-space-3);
}

.card {
  display: flex;
  overflow: hidden;
  cursor: pointer;
  background: var(--tide-surface);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  transition: border-color 0.15s ease;
}

.card:hover {
  border-color: color-mix(in srgb, var(--tide-primary) 45%, transparent);
}

.stripe {
  width: 4px;
  flex: none;
}

.card-body {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: var(--tide-space-3);
  min-width: 0;
  flex: 1;
}

.card-top {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  font-size: 12px;
  color: var(--tide-text-muted);
}

.mood {
  padding: 0 8px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--tide-primary) 10%, transparent);
  color: var(--tide-primary);
}

.card h3 {
  margin: 0;
  font-size: var(--tide-font-base);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.excerpt {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.7;
  color: var(--tide-text-muted);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

.card-foot {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  font-size: 12px;
  color: var(--tide-text-muted);
}

.del {
  margin-left: auto;
  border: none;
  background: none;
  cursor: pointer;
  color: var(--tide-text-muted);
  opacity: 0;
  transition: opacity 0.15s ease;
}

.card:hover .del {
  opacity: 1;
}

.del:hover {
  color: var(--tide-danger);
}

/* ---------- 编辑器 ---------- */
.edit-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--tide-space-3);
}

.back {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 0;
  border: none;
  background: none;
  cursor: pointer;
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.head-right {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
}

.save-state {
  font-size: 12px;
  color: var(--tide-text-muted);
}

.save-state.failed {
  color: var(--tide-danger);
}

.paper {
  padding: var(--tide-space-5);
  border-radius: var(--tide-radius);
  border: 1px solid var(--tide-border);
  box-shadow: 0 1px 2px rgba(0, 0, 0, 0.04);
  color: var(--tide-text);
}

.paper-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: var(--tide-space-3);
}

.word-count {
  font-size: 12px;
  opacity: 0.7;
}

.title-input {
  width: 100%;
  border: none;
  border-bottom: 1px solid color-mix(in srgb, var(--tide-text-muted) 25%, transparent);
  background: transparent;
  padding: 6px 0;
  font-size: 22px;
  color: inherit;
  outline: none;
}

.title-input::placeholder {
  color: color-mix(in srgb, var(--tide-text-muted) 70%, transparent);
}

.toolbar {
  display: flex;
  align-items: center;
  gap: 2px;
  flex-wrap: wrap;
  margin: var(--tide-space-3) 0;
}

.toolbar button {
  min-width: 30px;
  height: 28px;
  padding: 0 6px;
  border: 1px solid transparent;
  border-radius: var(--tide-radius-sm);
  background: transparent;
  cursor: pointer;
  font-size: 13px;
  color: inherit;
  opacity: 0.75;
}

.toolbar button:hover {
  opacity: 1;
  border-color: var(--tide-border);
  background: color-mix(in srgb, var(--tide-text-muted) 8%, transparent);
}

.sep {
  width: 1px;
  height: 16px;
  margin: 0 6px;
  background: var(--tide-border);
}

.emoji-panel {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: var(--tide-space-3);
  margin-bottom: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-sm);
  background: var(--tide-surface);
}

.emoji-group {
  display: flex;
  align-items: center;
  gap: 4px;
  flex-wrap: wrap;
}

.emoji-label {
  width: 36px;
  flex: none;
  font-size: 12px;
  color: var(--tide-text-muted);
}

.emoji {
  border: none;
  background: none;
  cursor: pointer;
  font-size: 18px;
  line-height: 1;
  padding: 2px;
  border-radius: 4px;
}

.emoji:hover {
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
}

.editor {
  min-height: 320px;
  margin-top: var(--tide-space-3);
  font-size: var(--tide-font-base);
  line-height: 1.9;
  outline: none;
}

.editor:empty::before {
  content: attr(data-placeholder);
  color: color-mix(in srgb, var(--tide-text-muted) 65%, transparent);
  pointer-events: none;
}

.editor :deep(blockquote) {
  margin: var(--tide-space-2) 0;
  padding-left: var(--tide-space-3);
  border-left: 3px solid color-mix(in srgb, var(--tide-primary) 40%, transparent);
  color: var(--tide-text-muted);
}

.mood-linked {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-top: var(--tide-space-3);
  padding-top: var(--tide-space-2);
  border-top: 1px dashed color-mix(in srgb, var(--tide-text-muted) 30%, transparent);
  font-size: 12px;
  opacity: 0.8;
}

.mood-chip {
  padding: 0 8px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
  color: var(--tide-primary);
}

/* ---------- 背景选择 ---------- */
.bg-picker {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  flex-wrap: wrap;
}

.bg-label {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--tide-text-muted);
}

.bg-item {
  width: 56px;
  height: 40px;
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-sm);
  cursor: pointer;
  font-size: 10px;
  color: var(--tide-text-muted);
  display: inline-flex;
  align-items: center;
  justify-content: center;
  overflow: hidden;
}

.bg-item.on {
  border-color: var(--tide-primary);
  box-shadow: 0 0 0 1px var(--tide-primary);
}

.bg-item span {
  background: rgba(255, 255, 255, 0.72);
  padding: 1px 4px;
  border-radius: 3px;
}

.empty {
  margin: 0;
  padding: var(--tide-space-5);
  text-align: center;
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}
</style>
