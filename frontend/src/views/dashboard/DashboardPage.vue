<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { EditPen, Search, ChatDotRound, Notebook, ArrowRight } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useQuotaStore } from '@/stores/quota'
import { recordApi, dashboardApi, type MoodRecordVO, type DashboardVO } from '@/api'
import TideSea from '@/components/color/TideSea.vue'
import TrendPanel from '@/components/dashboard/TrendPanel.vue'

/**
 * 今日页。
 *
 * 首页的信息优先级按「用户此刻最需要什么」排序，而不是按功能多少排序：
 * 1 先给一个 3 秒能完成的动作（记录心情）；
 * 2 再给不需要任何成本的出口（自助索引：不调模型、不计配额）；
 * 3 最后才是 AI 对话。
 *
 * 这个顺序是设计立场：AI 是增强手段，不是入口。把 AI 放第一位会让用户
 * 形成「有事就问 AI」的依赖，而这恰好是本项目要避免的（FR-69 / ADR-05）。
 */

const router = useRouter()
const auth = useAuthStore()
const quota = useQuotaStore()

const recent = ref<MoodRecordVO[]>([])
const recentLoading = ref(false)

/**
 * 回顾面板的数据（FR-40）。
 *
 * 一次请求拿全部指标，而不是在这里各算一遍：连续天数、记录天数、
 * 情绪曲线、情绪分布、最近测评、待办计划互相之间是有口径关系的
 * （都用同一份日期集合）。前端各算一遍必然会和曲线对不上。
 */
const dash = ref<DashboardVO | null>(null)
const dashDays = ref(7)

async function loadDash() {
  try {
    dash.value = await dashboardApi.get(dashDays.value)
  } catch {
    // 首页不该因为一个统计接口挂掉而白屏
    dash.value = null
  }
}

async function changeRange(days: number) {
  dashDays.value = days
  await loadDash()
}

const greeting = computed(() => {
  const h = new Date().getHours()
  if (h < 6) return '夜深了'
  if (h < 11) return '早上好'
  if (h < 14) return '中午好'
  if (h < 18) return '下午好'
  return '晚上好'
})

/**
 * 连续记录天数：只依赖列表里已排序的日期，不做额外接口。
 *
 * 【必须用本地日期拼接】
 * 不能用 toISOString().slice(0,10)：它返回 UTC 日期，东八区在 00:00~08:00 之间
 * 会把「本地今天」算成 UTC 的昨天，导致凌晨打开页面时连续天数凭空断掉。
 * 这个 bug 只在夜间复现，白天测试永远看不到。
 */
const streak = computed(() => {
  if (!recent.value.length) return 0
  const days = new Set(recent.value.map((r) => r.recordDate))
  const localKey = (d: Date) =>
    `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(
      d.getDate()
    ).padStart(2, '0')}`

  let n = 0
  const d = new Date()
  for (;;) {
    if (!days.has(localKey(d))) break
    n += 1
    d.setDate(d.getDate() - 1)
  }
  return n
})

const quotaText = computed(() => {
  const s = quota.snapshot
  if (!s) return '配额加载中'
  return `今日还剩 ${s.dailyRemaining} / ${s.dailyLimit} 次 AI 对话`
})

const quotaPercent = computed(() => {
  const s = quota.snapshot
  if (!s || !s.dailyLimit) return 0
  return Math.round((s.dailyRemaining / s.dailyLimit) * 100)
})

onMounted(async () => {
  recentLoading.value = true
  try {
    const page = await recordApi.list(1, 7)
    recent.value = page.items
  } catch {
    // 骨架阶段后端可能未启动，首页不应因此白屏
    recent.value = []
  } finally {
    recentLoading.value = false
  }
  quota.refresh().catch(() => undefined)
  loadDash()
})

function go(name: string) {
  router.push({ name })
}

/** 情绪分档只用于着色，不参与任何计算或判定 */
/**
 * 情绪大类的「色调」，只用于列表里的一点点视觉区分。
 *
 * <p>用大类的 code 而不是情绪名来分类，是因为文案可能被调整（「烦躁」改成「心烦」），
 * 而 code 是稳定的。这里的 3 个色调不是「好坏判断」——
 * 焦虑和低落都归为 low，不是因为它们「不好」，而是因为它们需要更安静的视觉重量。
 */
/**
 * 情绪大类的视觉色调，只做轻微区分，不作任何「好坏」判断。
 *
 * <p>按中文名匹配而不是按 id 或 code 匹配：id 换库会变；
 * 而 code 后端没在列表接口里返回，为一个装饰性类名多加一个字段不划算。
 * 名称匹配不上时统一返回 mid（中性），因此新增大类不会出现无样式的元素。
 */
function toneClass(r: MoodRecordVO) {
  const name = r.emotionName || ''
  if (name === '愉快' || name === '平静') return 'good'
  if (name === '疲惫') return 'mid'
  if (['低落', '烦躁', '焦虑', '愤怒', '羞耻'].includes(name)) return 'low'
  return 'mid'
}
</script>

<template>
  <div class="dash">
    <section class="hello">
      <h1>{{ greeting }}，{{ auth.nickname || '朋友' }}</h1>
      <p class="sub">
        这里是你的记录与练习空间。不用写得好，写下来就算数。
      </p>
    </section>

    <!-- 第一优先：记录，3 秒可完成 -->
    <section class="card primary-card" @click="go('record')">
      <div class="card-main">
        <el-icon class="ico"><EditPen /></el-icon>
        <div>
          <h2>记一下现在的心情</h2>
          <p>选一个分数、写一句话。不需要分析，也不需要结论。</p>
        </div>
      </div>
      <el-icon class="arrow"><ArrowRight /></el-icon>
    </section>

    <div class="grid">
      <!-- 第二优先：零成本的出口 -->
      <section class="card" @click="go('self-index')">
        <el-icon class="ico accent"><Search /></el-icon>
        <h3>自助索引</h3>
        <p>「我这是什么情绪」「这算哪种认知扭曲」——本地查，不消耗配额，断网也能用。</p>
        <span class="tag-free">不调模型 · 不计配额</span>
      </section>

      <!-- 第三优先：AI -->
      <section class="card" @click="go('ai')">
        <el-icon class="ico info"><ChatDotRound /></el-icon>
        <h3>和 AI 聊一聊</h3>
        <p>需要来回梳理的时候再用。每次对话消耗 1 次配额。</p>
        <span class="tag-quota">{{ quotaText }}</span>
      </section>

      <section class="card" @click="go('exercise')">
        <el-icon class="ico success"><Notebook /></el-icon>
        <h3>CBT 练习</h3>
        <p>思维记录、行为激活、呼吸练习。按你现在的状态选，不用全部做完。</p>
      </section>
    </div>

    <!-- 配额可视化：让消耗可见，避免「怎么突然不能用了」 -->
    <section class="quota-bar">
      <div class="quota-head">
        <span>今日 AI 配额</span>
        <span class="quota-num">{{ quotaText }}</span>
      </div>
      <div class="bar">
        <div class="bar-fill" :style="{ width: quotaPercent + '%' }" />
      </div>
      <p class="quota-note">
        免费版每日 60 次、每小时 30 次；会员每日 200 次、每小时 60 次。
        上限同时存在是为了防止短时间连刷。
      </p>
    </section>

    <section class="recent">
      <div class="recent-head">
        <h2>最近记录</h2>
        <span v-if="streak > 0" class="streak">连续 {{ streak }} 天</span>
      </div>

      <div v-loading="recentLoading" class="list">
        <div v-if="!recent.length" class="empty">
          <p>还没有记录。</p>
          <p class="sub">第一条最难，写下「今天有点累」也算。</p>
        </div>
        <div v-for="r in recent" :key="r.id" class="row">
          <!-- 有色彩时画潮汐海面，没有则退回情绪色调的小圆点 -->
          <div v-if="r.color" class="sea-thumb">
            <TideSea
              :hex="r.color.hex"
              :intensity="r.intensity"
              :date="r.recordDate"
              size="sm"
              :radius="8"
            />
          </div>
          <span v-else class="emotion-dot" :class="toneClass(r)" />

          <div class="row-main">
            <div class="row-top">
              <span class="emotion" :class="toneClass(r)">
                {{ r.emotionName || '未分类' }}
                <em v-if="r.emotionWord">{{ r.emotionWord }}</em>
              </span>
              <span v-if="r.color" class="color-name">
                {{ r.color.customName || r.color.autoName }}
              </span>
              <span class="date">{{ r.recordDate }} {{ r.slotLabel }}</span>
            </div>
            <p class="note">{{ r.note || '（未写备注）' }}</p>
          </div>
        </div>
      </div>

      <el-button text type="primary" @click="go('calendar')">查看日历视图</el-button>
    </section>

    <!-- 回顾：把「最近怎么样」从一天放大到一段时间（FR-40） -->
    <TrendPanel v-if="dash" :data="dash" @change-range="changeRange" />
  </div>
</template>

<style scoped>
.dash {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-4);
}

.hello h1 {
  margin: 0 0 6px;
  font-size: var(--tide-font-xl);
  font-weight: 600;
}

.hello .sub {
  margin: 0;
  color: var(--tide-text-muted);
  font-size: var(--tide-font-sm);
  line-height: 1.7;
}

.card {
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
  cursor: pointer;
  transition: border-color 0.2s, box-shadow 0.2s, transform 0.2s;
}

.card:hover {
  border-color: color-mix(in srgb, var(--tide-primary) 45%, var(--tide-border));
  box-shadow: 0 6px 20px rgb(0 0 0 / 6%);
  transform: translateY(-1px);
}

.card h2,
.card h3 {
  margin: 0 0 6px;
  font-size: var(--tide-font-base);
  font-weight: 600;
}

.card p {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.primary-card {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: var(--tide-space-4);
  border-color: color-mix(in srgb, var(--tide-primary) 35%, var(--tide-border));
  background: color-mix(in srgb, var(--tide-primary) 6%, var(--tide-surface));
}

.card-main {
  display: flex;
  align-items: flex-start;
  gap: var(--tide-space-3);
}

.ico {
  font-size: 22px;
  color: var(--tide-primary);
}

.ico.accent { color: var(--tide-accent); }
.ico.info { color: var(--tide-info); }
.ico.success { color: var(--tide-success); }

.arrow {
  color: var(--tide-primary);
}

.grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(240px, 1fr));
  gap: var(--tide-space-3);
}

.tag-free,
.tag-quota {
  display: inline-block;
  margin-top: var(--tide-space-2);
  padding: 2px 8px;
  border-radius: 4px;
  font-size: 11px;
}

.tag-free {
  color: var(--tide-success);
  background: color-mix(in srgb, var(--tide-success) 12%, transparent);
}

.tag-quota {
  color: var(--tide-warn);
  background: color-mix(in srgb, var(--tide-warn) 12%, transparent);
}

.quota-bar {
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.quota-head {
  display: flex;
  justify-content: space-between;
  font-size: var(--tide-font-sm);
  margin-bottom: var(--tide-space-2);
}

.quota-num {
  color: var(--tide-primary);
  font-weight: 600;
}

.bar {
  height: 8px;
  border-radius: 999px;
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
  overflow: hidden;
}

.bar-fill {
  height: 100%;
  border-radius: 999px;
  background: var(--tide-primary);
  transition: width 0.4s ease;
}

.quota-note {
  margin: var(--tide-space-2) 0 0;
  font-size: 12px;
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.recent-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-bottom: var(--tide-space-2);
}

.recent-head h2 {
  margin: 0;
  font-size: var(--tide-font-lg);
}

.streak {
  padding: 2px 10px;
  border-radius: 999px;
  font-size: 12px;
  color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 10%, transparent);
}

.list {
  display: flex;
  flex-direction: column;
  gap: 6px;
  min-height: 60px;
}

/*
  每条记录左侧放一块「当天海面」。
  列宽固定 44px：日历/列表里色块尺寸必须一致，
  否则一屏里出现大小不一的色块，看起来像排版出错而不是信息层次。
*/
.row {
  display: grid;
  grid-template-columns: 44px 1fr;
  align-items: center;
  gap: var(--tide-space-3);
  padding: 8px var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-sm);
  background: var(--tide-surface);
  font-size: var(--tide-font-sm);
}

.sea-thumb {
  width: 44px;
  height: 44px;
  border-radius: 8px;
  overflow: hidden;
  flex: none;
}

/* 没有色彩时的退路：一个纯色小圆点，不能留空 */
.emotion-dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  margin-left: 17px;
  background: var(--tide-text-muted);
}

.emotion-dot.good { background: var(--tide-success); }
.emotion-dot.mid { background: var(--tide-warn); }
.emotion-dot.low { background: var(--tide-danger); }

.row-main {
  display: flex;
  flex-direction: column;
  gap: 3px;
  min-width: 0;
}

.row-top {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  min-width: 0;
}

.color-name {
  font-size: 11px;
  color: var(--tide-text-muted);
  padding: 1px 6px;
  border-radius: 4px;
  background: color-mix(in srgb, var(--tide-text) 6%, transparent);
  white-space: nowrap;
}

.date {
  margin-left: auto;
  color: var(--tide-text-muted);
  font-variant-numeric: tabular-nums;
  white-space: nowrap;
  font-size: 11px;
}

/*
  情绪标签：大类名实心、细分词浅色跟在后面。
  不用固定宽度的方块（原来的做法是显示一个数字），因为「焦虑」是 2~3 个字，
  宽度不固定，用内联标签比定宽方块更自然。
*/
.emotion {
  display: inline-flex;
  align-items: baseline;
  gap: 4px;
  padding: 2px 8px;
  border-radius: 6px;
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}

.emotion em {
  font-style: normal;
  font-size: 11px;
  font-weight: 400;
  opacity: 0.75;
}

.emotion.good { color: var(--tide-success); background: color-mix(in srgb, var(--tide-success) 14%, transparent); }
.emotion.mid { color: var(--tide-warn); background: color-mix(in srgb, var(--tide-warn) 14%, transparent); }
.emotion.low { color: var(--tide-danger); background: color-mix(in srgb, var(--tide-danger) 14%, transparent); }

.note {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--tide-text);
}

.empty {
  padding: var(--tide-space-4);
  text-align: center;
  border: 1px dashed var(--tide-border);
  border-radius: var(--tide-radius);
}

.empty p {
  margin: 0 0 4px;
}

.empty .sub {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}
</style>
