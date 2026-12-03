<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Search } from '@element-plus/icons-vue'
import { selfIndexApi, type SelfIndexItem } from '@/api'

/**
 * 自助索引（FR-69 / ADR-05）。
 *
 * 设计要点：
 * 1 全程不调模型、不计配额、断网可用——这是它存在的意义，不是 AI 的降级分支；
 * 2 命中后不自动跳 AI，必须用户主动点「就这个聊一聊」才计 1 次配额；
 * 3 未命中是合法结果，直接引导去记录，不阻塞。
 */

const router = useRouter()
const keyword = ref('')
const kind = ref<'EMOTION' | 'DISTORTION' | 'PRACTICE' | ''>('')
const list = ref<SelfIndexItem[]>([])
const searched = ref(false)
const loading = ref(false)

const tabs = [
  { key: 'EMOTION', label: '我这是什么情绪' },
  { key: 'DISTORTION', label: '这算哪种认知扭曲' },
  { key: 'PRACTICE', label: '我现在能做什么' }
] as const

const kindLabel = computed(() =>
  kind.value === 'EMOTION' ? '情绪词' : kind.value === 'DISTORTION' ? '认知扭曲' : '练习入口'
)

async function load(k?: string) {
  loading.value = true
  try {
    list.value = await selfIndexApi.byKind(k ?? 'EMOTION')
  } finally {
    loading.value = false
  }
}

async function search() {
  searched.value = true
  if (!keyword.value.trim()) {
    await load(kind.value || 'EMOTION')
    return
  }
  loading.value = true
  try {
    list.value = await selfIndexApi.search(keyword.value.trim(), kind.value || undefined)
  } finally {
    loading.value = false
  }
}

async function switchKind(k: 'EMOTION' | 'DISTORTION' | 'PRACTICE') {
  kind.value = k
  keyword.value = ''
  searched.value = false
  await load(k)
}

function goChat(item: SelfIndexItem) {
  // 用户主动点击才进入 AI，并计 1 次配额
  router.push({ name: 'ai', query: { seed: item.title, from: 'self-index' } })
}

function goRecord() {
  router.push({ name: 'record' })
}

onMounted(() => load('EMOTION'))
</script>

<template>
  <div class="self-index">
    <header class="head">
      <h2>自助索引</h2>
      <p class="hint">
        本地检索，<strong>不调用模型、不消耗 AI 配额、断网也能用</strong>。
        先把感受说清楚，比直接问 AI 更有用。
      </p>
    </header>

    <div class="search">
      <el-input
        v-model="keyword"
        placeholder="输入一个词，例如「心慌」「总是」「撑不住」"
        size="large"
        :prefix-icon="Search"
        clearable
        @keyup.enter="search"
        @clear="search"
      />
      <el-button type="primary" size="large" @click="search">检索</el-button>
    </div>

    <div class="tabs">
      <button
        v-for="t in tabs"
        :key="t.key"
        class="tab"
        :class="{ active: kind === t.key }"
        @click="switchKind(t.key)"
      >
        {{ t.label }}
      </button>
    </div>

    <div v-loading="loading" class="results">
      <div v-if="!list.length && searched" class="empty">
        <p>没有匹配到「{{ keyword }}」。</p>
        <p class="sub">换个更口语的说法，或直接去记录——记录本身就是有效的。</p>
        <el-button text type="primary" @click="goRecord">去记录</el-button>
      </div>

      <article v-for="item in list" :key="item.code" class="card">
        <div class="card-head">
          <span class="badge">{{ kindLabel }}</span>
          <h3>{{ item.title }}</h3>
        </div>
        <p class="summary">{{ item.summary }}</p>
        <p v-if="item.clue" class="clue">
          <span class="label">线索</span>{{ item.clue }}
        </p>
        <p v-if="item.microAction" class="action">
          <span class="label">现在能做</span>{{ item.microAction }}
        </p>
        <div class="ops">
          <el-button size="small" type="primary" plain @click="goChat(item)">
            就这个和 AI 聊一聊
          </el-button>
          <span class="quota-tip">点击后计入 1 次配额</span>
        </div>
      </article>
    </div>
  </div>
</template>

<style scoped>
.self-index {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-3);
}

.head h2 {
  margin: 0 0 6px;
  font-size: var(--tide-font-lg);
  color: var(--tide-text);
}

.hint {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.hint strong {
  color: var(--tide-primary);
}

.search {
  display: flex;
  gap: var(--tide-space-2);
}

.tabs {
  display: flex;
  gap: var(--tide-space-2);
  flex-wrap: wrap;
}

.tab {
  padding: 6px 14px;
  border: 1px solid var(--tide-border);
  border-radius: 999px;
  background: transparent;
  color: var(--tide-text-muted);
  font-size: var(--tide-font-sm);
  cursor: pointer;
  transition: all 0.18s;
}

.tab:hover {
  border-color: var(--tide-primary);
  color: var(--tide-primary);
}

.tab.active {
  background: var(--tide-primary);
  border-color: var(--tide-primary);
  color: #fff;
}

.results {
  display: grid;
  gap: var(--tide-space-3);
  min-height: 120px;
}

.card {
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
  transition: box-shadow 0.2s, border-color 0.2s;
}

.card:hover {
  border-color: color-mix(in srgb, var(--tide-primary) 40%, var(--tide-border));
  box-shadow: 0 4px 16px rgb(0 0 0 / 5%);
}

.card-head {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  margin-bottom: 6px;
}

.badge {
  padding: 1px 8px;
  border-radius: 4px;
  font-size: 11px;
  color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
}

.card-head h3 {
  margin: 0;
  font-size: var(--tide-font-base);
  font-weight: 600;
}

.summary {
  margin: 0 0 8px;
  line-height: 1.7;
  color: var(--tide-text);
}

.clue,
.action {
  margin: 0 0 6px;
  font-size: var(--tide-font-sm);
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.label {
  display: inline-block;
  min-width: 56px;
  margin-right: 6px;
  color: var(--tide-accent);
  font-weight: 600;
}

.ops {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  margin-top: var(--tide-space-2);
  padding-top: var(--tide-space-2);
  border-top: 1px dashed var(--tide-border);
}

.quota-tip {
  font-size: 12px;
  color: var(--tide-text-muted);
}

.empty {
  padding: var(--tide-space-5) var(--tide-space-3);
  text-align: center;
  border: 1px dashed var(--tide-border);
  border-radius: var(--tide-radius);
}

.empty p {
  margin: 0 0 6px;
}

.empty .sub {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}
</style>
