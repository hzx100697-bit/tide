<script setup lang="ts">
import { nextTick, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { insightApi } from '@/api'

/**
 * FR-46 知识库问答。
 *
 * 这是「有出处」的问答：回答只来自知识库切片，检索不到就直接拒答并给替代方案，
 * 而不是让模型自由发挥。因此 UI 必须把 sources 摆在和回答同等的位置——
 * 用户点开就能核对，才谈得上「有出处」。
 *
 * degraded=true 表示当前没有大模型，是纯检索拼接的答案。
 * 这种情况必须显式告知，不能假装是模型生成的。
 */

const question = ref('')
const asking = ref(false)
const history = ref<any[]>([])

const EXAMPLES = [
  '焦虑的时候可以做什么',
  '睡不着怎么办',
  '什么是认知偏差',
  '情绪强度太高时怎么降下来',
  '如何开始写思维记录'
]

async function ask(q?: string) {
  const text = (q ?? question.value).trim()
  if (text.length < 2) {
    ElMessage.warning('把问题说得再具体一点，比如「睡不着怎么办」')
    return
  }
  asking.value = true
  const item: any = { q: text, loading: true }
  history.value.push(item)
  question.value = ''
  await nextTick()
  try {
    const r: any = await insightApi.askKnowledge(text)
    item.answer = r.answer
    item.sources = r.sources ?? []
    item.matched = r.matched
    item.degraded = r.degraded
    item.suggestion = r.suggestion
  } catch (e: any) {
    item.answer = e?.message || '请求失败'
    item.error = true
  } finally {
    item.loading = false
    asking.value = false
  }
}

function reset() {
  history.value = []
}
</script>

<template>
  <div class="page">
    <header class="head">
      <div>
        <h1>知识库问答</h1>
        <p class="sub">回答只来自知识库原文，检索不到会直接说「没找到」，不编造</p>
      </div>
      <el-button v-if="history.length" size="small" text @click="reset">清空</el-button>
    </header>

    <section v-if="!history.length" class="card intro">
      <h2>可以这样问</h2>
      <div class="examples">
        <button v-for="e in EXAMPLES" :key="e" class="example" @click="ask(e)">{{ e }}</button>
      </div>
      <p class="note">
        这里不走大模型自由生成：先用中文 2-gram 检索定位原文片段，
        再基于片段组织回答，因此结论可核对。代价是问法太偏时可能检索不到。
      </p>
    </section>

    <section v-for="(h, i) in history" :key="i" class="card qa">
      <div class="q">
        <span class="badge">问</span>
        <span>{{ h.q }}</span>
      </div>

      <div v-if="h.loading" class="a loading">正在检索知识库…</div>

      <template v-else>
        <div class="a" :class="{ muted: !h.matched }">
          <span class="badge a-badge">{{ h.matched ? '答' : '未' }}</span>
          <div class="a-body">
            <p v-for="(line, k) in String(h.answer || '').split('\n')" :key="k">{{ line }}</p>
            <p v-if="h.suggestion" class="suggestion">建议：{{ h.suggestion }}</p>
            <el-tag v-if="h.degraded" size="small" type="warning" effect="plain">
              未接入大模型，以下为本地检索拼接
            </el-tag>
          </div>
        </div>

        <div v-if="h.sources?.length" class="sources">
          <div class="sources-head">依据（{{ h.sources.length }} 段）</div>
          <div v-for="s in h.sources" :key="s.index" class="source">
            <span class="idx">[{{ s.index }}]</span>
            <div>
              <div class="source-title">
                {{ s.title }}<span v-if="s.chunkNo"> · 第 {{ s.chunkNo }} 段</span>
                <span class="score">相关度 {{ s.score }}</span>
              </div>
              <p class="snippet">{{ s.snippet }}</p>
            </div>
          </div>
        </div>
      </template>
    </section>

    <div class="composer">
      <el-input
        v-model="question"
        placeholder="描述你现在的困扰，越具体越容易检索到"
        maxlength="200"
        show-word-limit
        @keyup.enter="ask()"
      />
      <el-button type="primary" :loading="asking" @click="ask()">提问</el-button>
    </div>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 14px; padding-bottom: 72px; }
.head { display: flex; justify-content: space-between; align-items: flex-end; gap: 12px; flex-wrap: wrap; }
h1 { font-size: 20px; margin: 0; color: var(--tide-text); }
.sub { margin: 4px 0 0; color: var(--tide-text-muted); font-size: var(--tide-font-sm); }

.card { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 14px; padding: 16px; }
.intro h2 { font-size: 14px; margin: 0 0 12px; color: var(--tide-text); }
.examples { display: flex; flex-wrap: wrap; gap: 8px; }
.example { padding: 7px 12px; border-radius: 999px; cursor: pointer; font-size: 13px;
  border: 1px solid var(--tide-border); background: transparent; color: var(--tide-text); }
.example:hover { border-color: var(--tide-primary); color: var(--tide-primary); }
.note { margin: 14px 0 0; font-size: 12px; line-height: 1.8; color: var(--tide-text-muted); }

.qa { display: flex; flex-direction: column; gap: 12px; }
.q { display: flex; gap: 8px; align-items: flex-start; font-size: 14px; color: var(--tide-text); font-weight: 500; }
.badge { flex: none; font-size: 10px; padding: 2px 6px; border-radius: 4px; margin-top: 2px;
  background: color-mix(in srgb, var(--tide-primary) 14%, transparent); color: var(--tide-primary); }
.a { display: flex; gap: 8px; align-items: flex-start; font-size: 13px; line-height: 1.85; color: var(--tide-text); }
.a.muted { color: var(--tide-text-muted); }
.a-badge { background: color-mix(in srgb, var(--tide-accent) 18%, transparent); color: var(--tide-text); }
.a-body p { margin: 0 0 6px; }
.a.loading { color: var(--tide-text-muted); padding-left: 4px; }
.suggestion { font-size: 12px; color: var(--tide-text-muted); }

.sources { border-top: 1px dashed var(--tide-border); padding-top: 10px; }
.sources-head { font-size: 11px; color: var(--tide-text-muted); margin-bottom: 8px; }
.source { display: flex; gap: 8px; font-size: 12px; margin-bottom: 8px; }
.idx { color: var(--tide-primary); flex: none; }
.source-title { color: var(--tide-text); }
.score { margin-left: 8px; font-size: 10px; color: var(--tide-text-muted); }
.snippet { margin: 3px 0 0; font-size: 11px; line-height: 1.7; color: var(--tide-text-muted); }

.composer { position: sticky; bottom: 0; display: flex; gap: 8px; padding: 10px 0;
  background: color-mix(in srgb, var(--tide-bg) 92%, transparent); backdrop-filter: blur(6px); }
</style>
