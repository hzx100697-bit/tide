<script setup lang="ts">
import { ref, computed, nextTick, onMounted, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Promotion, RefreshRight, Search, WarningFilled } from '@element-plus/icons-vue'
import { aiApi } from '@/api'
import { useQuotaStore } from '@/stores/quota'
import { useAuthStore } from '@/stores/auth'

/**
 * AI 对话页（9.3 节，含五条降级路径）。
 *
 * 【本页最重要的设计约束】设计书 9.3 节规定：AI 是增强手段，不是依赖。
 * 因此每一条失败分支——配额用尽、模型超时、服务不可用、网络断开、输出被拦截——
 * 都不能只弹一句「请求失败」，必须同时给出<b>不依赖 AI 的替代动作</b>：
 * 自助索引、CBT 练习、记录。否则 AI 一挂，用户就无事可做，产品等于失效。
 *
 * 第二个约束：危机识别命中时，<b>聊天气泡让位于处置卡片</b>。
 * 不在对话流里插入一行警告文字，而是整块替换为可操作的求助信息——
 * 因为处于危机状态的人不会再往下滚动去找按钮。
 */

const route = useRoute()
const router = useRouter()
const quota = useQuotaStore()
const auth = useAuthStore()

interface Msg {
  id: number
  role: 'user' | 'assistant'
  content: string
  /** 该条回复对应的失败原因；有值时渲染降级卡片而非气泡 */
  failure?: FailureKind
}

/** 五条降级路径 + 正常 */
type FailureKind =
  | 'QUOTA_DAILY'
  | 'QUOTA_HOURLY'
  | 'TIMEOUT'
  | 'UNAVAILABLE'
  | 'NETWORK'

const sessionId = ref<number | null>(null)
const input = ref('')
const messages = ref<Msg[]>([])
const sending = ref(false)
const crisisLevel = ref(0)
let seq = 0

const scroller = ref<HTMLElement | null>(null)

const quotaLeft = computed(() => quota.snapshot?.dailyRemaining ?? 0)
const quotaExhausted = computed(() => !!quota.snapshot && quota.snapshot.dailyRemaining <= 0)

const canSend = computed(
  () => !!input.value.trim() && !sending.value && !quotaExhausted.value
)

/** 空态引导语：先给不需要成本的选项，再给 AI */
const starters = [
  '我最近总是睡不着，脑子里停不下来',
  '一想到要考试就心慌',
  '我和室友闹了点矛盾，一直在想这件事'
]

async function scrollToBottom() {
  await nextTick()
  const el = scroller.value
  if (el) el.scrollTop = el.scrollHeight
}

function push(role: 'user' | 'assistant', content: string, failure?: FailureKind) {
  messages.value.push({ id: ++seq, role, content, failure })
}

/**
 * 把后端错误映射到五条降级路径之一。
 * 判据只看 code，不看 HTTP 状态码——状态码在网关层可能被统一改写。
 */
function classify(e: unknown): FailureKind {
  const err = e as { response?: { data?: { code?: string } }; code?: string }
  const code = err?.response?.data?.code ?? ''
  if (code === 'QUOTA_DAILY_EXCEEDED') return 'QUOTA_DAILY'
  if (code === 'QUOTA_HOURLY_EXCEEDED') return 'QUOTA_HOURLY'
  if (code === 'AI_TIMEOUT') return 'TIMEOUT'
  if (code === 'AI_UNAVAILABLE' || code === 'AI_OUTPUT_BLOCKED') return 'UNAVAILABLE'
  return 'NETWORK'
}

const failureText: Record<FailureKind, { title: string; body: string }> = {
  QUOTA_DAILY: {
    title: '今天的对话次数用完了',
    body: '每日配额在次日 00:00 重置。这不影响你使用自助索引、练习和记录——它们本来就不消耗配额。'
  },
  QUOTA_HOURLY: {
    title: '这个小时用得比较密集',
    body: '小时上限是为了避免短时间连续请求。等一会儿就能继续，或者先用不需要等待的方式。'
  },
  TIMEOUT: {
    title: '这次回复太慢了',
    body: '模型在 45 秒内没有返回。这次不计配额，可以直接重试；如果连续两次都超时，说明服务端拥堵，建议改用其他方式。'
  },
  UNAVAILABLE: {
    title: 'AI 服务暂时不可用',
    body: '可能是上游厂商故障或维护。这与你无关，也不影响其他功能。'
  },
  NETWORK: {
    title: '网络连接中断',
    body: '请求没有送达。检查网络后可以重试，这次同样不计配额。'
  }
}

async function send(text?: string) {
  const content = (text ?? input.value).trim()
  if (!content || sending.value) return

  if (quotaExhausted.value) {
    push('assistant', '', 'QUOTA_DAILY')
    return
  }

  push('user', content)
  input.value = ''
  sending.value = true
  await scrollToBottom()

  try {
    const r = await aiApi.chat(sessionId.value, content)
    sessionId.value = r.sessionId
    crisisLevel.value = r.crisisLevel
    quota.apply(r.quota)
    push('assistant', r.reply)
  } catch (e) {
    push('assistant', '', classify(e))
    quota.refresh().catch(() => undefined)
  } finally {
    sending.value = false
    await scrollToBottom()
  }
}

function retry() {
  const last = [...messages.value].reverse().find((m) => m.role === 'user')
  if (!last) return
  // 移除尾部失败卡片后再发，避免对话流里堆一屏错误
  while (messages.value.length && messages.value[messages.value.length - 1].role === 'assistant'
    && messages.value[messages.value.length - 1].failure) {
    messages.value.pop()
  }
  send(last.content)
}

function newSession() {
  sessionId.value = null
  messages.value = []
  crisisLevel.value = 0
}

function go(name: string) {
  router.push({ name })
}

onMounted(async () => {
  quota.refresh().catch(() => undefined)
  // 从自助索引带过来的种子词：填入输入框但不自动发送
  // ——自动发送会让用户在没有意识到的情况下消耗配额
  const seed = route.query.seed
  if (typeof seed === 'string' && seed) {
    input.value = `我想聊聊「${seed}」`
  }
})

watch(
  () => messages.value.length,
  () => scrollToBottom()
)
</script>

<template>
  <div class="chat">
    <header class="head">
      <div>
        <h1>AI 陪伴</h1>
        <p class="sub">
          它不是心理咨询师，不会给你诊断。它能做的是帮你说清楚一件事。
          <strong>如果只是想查个词，用自助索引更快，也不消耗配额。</strong>
        </p>
      </div>
      <el-button v-if="messages.length" text size="small" @click="newSession">
        新对话
      </el-button>
    </header>

    <!-- 危机横幅：命中后置顶，不可关闭，优先于一切对话内容 -->
    <div v-if="crisisLevel > 0" class="crisis">
      <el-icon class="crisis-ico"><WarningFilled /></el-icon>
      <div class="crisis-body">
        <h2>先停一下</h2>
        <p>
          你刚才说的话让我有些担心你现在的安全。这种情况继续往下聊意义不大，
          更重要的事是让一个真实的人知道你现在的情况。
        </p>
        <ul>
          <li><strong>全国 24 小时心理援助热线：400-161-9995</strong></li>
          <li>北京心理危机研究与干预中心：010-8295-1332</li>
          <li>紧急情况（已采取行动或有具体计划）：直接拨打 120</li>
        </ul>
        <div class="crisis-ops">
          <el-button type="danger" plain @click="go('safety')">打开我的安全计划</el-button>
          <el-button text @click="go('exercise')">先做一次呼吸练习</el-button>
        </div>
      </div>
    </div>

    <section ref="scroller" class="stream" :class="{ empty: !messages.length }">
      <!-- 空态：三个可直接点的开场，降低「不知道说什么」的门槛 -->
      <div v-if="!messages.length" class="welcome">
        <p class="welcome-title">想从哪里开始？</p>
        <div class="starters">
          <button v-for="s in starters" :key="s" class="starter" @click="send(s)">
            {{ s }}
          </button>
        </div>
        <div class="free-route">
          <span>不想消耗配额？</span>
          <el-button text type="primary" size="small" @click="go('self-index')">
            用自助索引查词
          </el-button>
        </div>
      </div>

      <template v-for="m in messages" :key="m.id">
        <!-- 失败卡片：替换气泡，必须带替代动作 -->
        <div v-if="m.failure" class="failure" :class="m.failure.toLowerCase()">
          <div class="failure-head">
            <el-icon><WarningFilled /></el-icon>
            <strong>{{ failureText[m.failure].title }}</strong>
          </div>
          <p class="failure-body">{{ failureText[m.failure].body }}</p>
          <div class="failure-ops">
            <el-button
              v-if="m.failure === 'TIMEOUT' || m.failure === 'NETWORK' || m.failure === 'UNAVAILABLE'"
              size="small"
              type="primary"
              plain
              :icon="RefreshRight"
              @click="retry"
            >
              重试
            </el-button>
            <el-button size="small" :icon="Search" @click="go('self-index')">
              去自助索引
            </el-button>
            <el-button size="small" @click="go('exercise')">做练习</el-button>
            <el-button size="small" text @click="go('record')">先记下来</el-button>
          </div>
        </div>

        <!-- 正常气泡 -->
        <div v-else class="bubble" :class="m.role">
          <span v-if="m.role === 'assistant'" class="who">潮汐</span>
          <p class="text">{{ m.content }}</p>
        </div>
      </template>

      <div v-if="sending" class="typing">
        <span class="dot" /><span class="dot" /><span class="dot" />
        <span class="typing-text">正在组织语言…</span>
      </div>
    </section>

    <footer class="composer">
      <div class="quota-line">
        <span v-if="quota.snapshot" class="quota-text">
          今日剩 {{ quotaLeft }} / {{ quota.snapshot.dailyLimit }} 次
          <span v-if="auth.vip" class="vip-mark">会员</span>
        </span>
        <span v-else class="quota-text">配额查询中</span>
        <span class="tip">每次发送消耗 1 次配额</span>
      </div>

      <div class="input-row">
        <el-input
          v-model="input"
          type="textarea"
          :rows="2"
          resize="none"
          maxlength="2000"
          placeholder="说说发生了什么，或者此刻脑子里的那句话…"
          @keydown.enter.exact.prevent="send()"
        />
        <el-button
          type="primary"
          size="large"
          :icon="Promotion"
          :loading="sending"
          :disabled="!canSend"
          @click="send()"
        >
          发送
        </el-button>
      </div>

      <p class="legal">
        AI 生成内容仅供参考，不构成医疗建议。如有自伤风险，请立即联系上方热线或 120。
      </p>
    </footer>
  </div>
</template>

<style scoped>
.chat {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-3);
  height: calc(100vh - 56px - var(--tide-space-4) * 2);
  min-height: 520px;
}

.head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--tide-space-3);
}

.head h1 {
  margin: 0 0 4px;
  font-size: var(--tide-font-lg);
}

.head .sub {
  margin: 0;
  max-width: 620px;
  font-size: 12px;
  line-height: 1.8;
  color: var(--tide-text-muted);
}

.head .sub strong {
  color: var(--tide-primary);
}

/* ---------- 危机横幅 ---------- */

.crisis {
  display: flex;
  gap: var(--tide-space-3);
  padding: var(--tide-space-3);
  border: 1px solid color-mix(in srgb, var(--tide-danger) 45%, var(--tide-border));
  border-left-width: 4px;
  border-radius: var(--tide-radius);
  background: color-mix(in srgb, var(--tide-danger) 7%, var(--tide-surface));
}

.crisis-ico {
  flex-shrink: 0;
  margin-top: 2px;
  font-size: 20px;
  color: var(--tide-danger);
}

.crisis-body h2 {
  margin: 0 0 6px;
  font-size: var(--tide-font-base);
  color: var(--tide-danger);
}

.crisis-body p {
  margin: 0 0 var(--tide-space-2);
  font-size: var(--tide-font-sm);
  line-height: 1.8;
}

.crisis-body ul {
  margin: 0 0 var(--tide-space-2);
  padding-left: 18px;
  font-size: var(--tide-font-sm);
  line-height: 2;
}

.crisis-body strong {
  color: var(--tide-danger);
}

.crisis-ops {
  display: flex;
  gap: var(--tide-space-2);
  flex-wrap: wrap;
}

/* ---------- 消息流 ---------- */

.stream {
  flex: 1;
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-3);
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
  overflow-y: auto;
}

.stream.empty {
  justify-content: center;
}

.welcome {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: var(--tide-space-3);
  padding: var(--tide-space-4) 0;
}

.welcome-title {
  margin: 0;
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.starters {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
  width: 100%;
  max-width: 460px;
}

.starter {
  padding: 10px 14px;
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-sm);
  background: transparent;
  color: var(--tide-text);
  font-size: var(--tide-font-sm);
  text-align: left;
  cursor: pointer;
  transition: all 0.16s;
}

.starter:hover {
  border-color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 6%, transparent);
}

.free-route {
  display: flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--tide-text-muted);
}

.bubble {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-width: 78%;
}

.bubble.user {
  align-self: flex-end;
  align-items: flex-end;
}

.bubble.assistant {
  align-self: flex-start;
}

.who {
  font-size: 11px;
  color: var(--tide-text-muted);
}

.text {
  margin: 0;
  padding: 10px 14px;
  border-radius: var(--tide-radius);
  font-size: var(--tide-font-sm);
  line-height: 1.85;
  white-space: pre-wrap;
  word-break: break-word;
}

.bubble.user .text {
  color: #fff;
  background: var(--tide-primary);
  border-bottom-right-radius: 4px;
}

.bubble.assistant .text {
  color: var(--tide-text);
  background: color-mix(in srgb, var(--tide-primary) 7%, transparent);
  border-bottom-left-radius: 4px;
}

/* ---------- 降级卡片 ---------- */

.failure {
  align-self: stretch;
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-left-width: 3px;
  border-radius: var(--tide-radius-sm);
  background: color-mix(in srgb, var(--tide-warn) 5%, transparent);
}

.failure.quota_daily,
.failure.quota_hourly {
  border-left-color: var(--tide-warn);
}

.failure.timeout,
.failure.unavailable,
.failure.network {
  border-left-color: var(--tide-info);
}

.failure-head {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 6px;
  font-size: var(--tide-font-sm);
  color: var(--tide-text);
}

.failure-body {
  margin: 0 0 var(--tide-space-2);
  font-size: 12px;
  line-height: 1.8;
  color: var(--tide-text-muted);
}

.failure-ops {
  display: flex;
  gap: 6px;
  flex-wrap: wrap;
}

.typing {
  display: flex;
  align-items: center;
  gap: 4px;
  padding: 4px 0;
}

.typing .dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--tide-text-muted);
  animation: blink 1.2s infinite ease-in-out;
}

.typing .dot:nth-child(2) { animation-delay: 0.15s; }
.typing .dot:nth-child(3) { animation-delay: 0.3s; }

.typing-text {
  margin-left: 6px;
  font-size: 12px;
  color: var(--tide-text-muted);
}

@keyframes blink {
  0%, 60%, 100% { opacity: 0.25; }
  30% { opacity: 1; }
}

/* ---------- 输入区 ---------- */

.composer {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
}

.quota-line {
  display: flex;
  justify-content: space-between;
  font-size: 12px;
  color: var(--tide-text-muted);
}

.quota-text {
  font-variant-numeric: tabular-nums;
}

.vip-mark {
  margin-left: 6px;
  padding: 0 5px;
  border-radius: 3px;
  font-size: 10px;
  font-weight: 700;
  color: #fff;
  background: var(--tide-warn);
}

.input-row {
  display: flex;
  gap: var(--tide-space-2);
  align-items: flex-end;
}

.input-row :deep(.el-textarea__inner) {
  border-radius: var(--tide-radius-sm);
  font-family: inherit;
  font-size: var(--tide-font-sm);
  line-height: 1.7;
}

.legal {
  margin: 0;
  font-size: 11px;
  line-height: 1.7;
  color: var(--tide-text-muted);
  text-align: center;
}

@media (max-width: 720px) {
  .chat {
    height: auto;
    min-height: 0;
  }
  .stream {
    min-height: 320px;
    max-height: 55vh;
  }
  .bubble {
    max-width: 92%;
  }
}
</style>
