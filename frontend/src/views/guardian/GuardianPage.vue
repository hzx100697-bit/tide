<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { minorApi } from '@/api'

/**
 * FR-53 未成年保护 / FR-54 家长绑定 / FR-55 家长端概览。
 *
 * 一个页面服务两种身份，靠 minor.status 判断：
 * - 未成年本人：生成绑定码、看自己的时长限制与宵禁、提申诉；
 * - 家长：输入码绑定、看孩子「状态」、调整每日限额。
 *
 * 【边界】概览只呈现分数、颜色、时长、睡眠。后端 overview 不返回任何正文，
 * 这里也不提供「点进去看内容」的入口——监护人知情权不等于阅读权。
 * riskAlert 只说「有一次风险提示」，不展示触发内容，否则孩子不会再如实记录。
 */

function v(row: any, key: string) {
  if (row == null) return undefined
  if (row[key] !== undefined) return row[key]
  return row[key.replace(/_([a-z])/g, (_, c) => c.toUpperCase())]
}

const loading = ref(false)
const status = ref<any>({ minorMode: false })
/** /guardian/bindings 返回的是 {children, guardians, viewLogs, privacy}，不是数组 */
const bindings = ref<any>({ children: [], guardians: [], privacy: '' })
const appeals = ref<any[]>([])
const code = ref('')
const codeExpire = ref(0)
const bindInput = ref('')
const relation = ref('MOTHER')

const overview = ref<any>(null)
const activeChild = ref<number | null>(null)
const limitDialog = ref(false)
const limitValue = ref(60)

const appealDialog = ref(false)
const appealForm = ref<any>({ type: 'TIME_LIMIT', content: '' })

const isMinor = computed(() => !!status.value.minorMode || !!status.value.isMinor)

async function load() {
  loading.value = true
  try {
    const [st, bg, ap] = await Promise.all([
      minorApi.status(), minorApi.bindings(), minorApi.appeals()
    ])
    status.value = st ?? {}
    bindings.value = (bg as any) ?? { children: [], guardians: [] }
    appeals.value = ap ?? []
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function genCode() {
  try {
    const r: any = await minorApi.bindCode()
    code.value = r?.code ?? ''
    codeExpire.value = Number(r?.expireMinutes ?? 10)
    ElMessage.success('绑定码已生成，10 分钟内有效，仅可使用一次')
  } catch (e: any) {
    ElMessage.error(e?.message || '生成失败')
  }
}

async function bind() {
  const c = bindInput.value.trim()
  if (c.length < 4) {
    ElMessage.warning('请输入孩子端生成的绑定码')
    return
  }
  try {
    await minorApi.bind(c, relation.value)
    ElMessage.success('已提交，等待孩子端确认')
    bindInput.value = ''
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '绑定失败')
  }
}

async function confirmBind(id: number) {
  try {
    await minorApi.confirmBind(id)
    ElMessage.success('已确认绑定')
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '确认失败')
  }
}

async function revoke(id: number) {
  try {
    await ElMessageBox.confirm('解除绑定后，你将看不到该孩子的状态。确认解除？', '确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await minorApi.revoke(id)
    ElMessage.success('已解除')
    if (activeChild.value) overview.value = null
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '操作失败')
  }
}

async function view(childId: number) {
  try {
    overview.value = await minorApi.overview(childId)
    activeChild.value = childId
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  }
}

function openLimit(childId: number, current?: number) {
  activeChild.value = childId
  limitValue.value = current ?? 60
  limitDialog.value = true
}

async function saveLimit() {
  if (!activeChild.value) return
  try {
    await minorApi.setLimit(activeChild.value, limitValue.value)
    ElMessage.success('已更新')
    limitDialog.value = false
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败')
  }
}

async function submitAppeal() {
  if (!appealForm.value.content.trim()) {
    ElMessage.warning('说明一下申诉理由')
    return
  }
  try {
    await minorApi.appeal({ type: appealForm.value.type, content: appealForm.value.content.trim() })
    ElMessage.success('已提交，等待处理')
    appealDialog.value = false
    appealForm.value.content = ''
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '提交失败')
  }
}

const APPEAL_STATE: Record<string, string> = {
  PENDING: '待处理', APPROVED: '已通过', REJECTED: '已驳回'
}

onMounted(load)
</script>

<template>
  <div class="page" v-loading="loading">
    <header class="head">
      <div>
        <h1>未成年保护与监护</h1>
        <p class="sub">家长能看到状态与趋势，但看不到任何记录正文</p>
      </div>
      <el-tag :type="isMinor ? 'warning' : 'info'" effect="plain">
        {{ isMinor ? '当前为未成年账号' : '当前为成年账号' }}
      </el-tag>
    </header>

    <!-- 未成年本人 -->
    <section v-if="isMinor" class="card">
      <div class="card-head"><h2>我的使用限制</h2></div>
      <div class="limit-grid">
        <div class="limit-item">
          <b>{{ status.dailyLimitMin ?? '—' }}</b>
          <span>每日可用（分钟）</span>
        </div>
        <div class="limit-item">
          <b>{{ status.todayUsedMin ?? 0 }}</b>
          <span>今日已用（分钟）</span>
        </div>
        <div class="limit-item">
          <b>{{ status.curfew ? '是' : '否' }}</b>
          <span>当前宵禁（22:00–06:00）</span>
        </div>
      </div>
      <p class="hint">{{ status.note || '时长用完后仍可查看已有记录与求助资源，不会被锁在门外。' }}</p>

      <div class="row">
        <el-button type="primary" size="small" @click="genCode">生成家长绑定码</el-button>
        <el-button size="small" @click="appealDialog = true">提交申诉</el-button>
      </div>

      <div v-if="code" class="code-box">
        <div class="code">{{ code }}</div>
        <p>{{ codeExpire }} 分钟内有效，仅可使用一次。请当面告知家长。</p>
      </div>
    </section>

    <!-- 家长绑定 -->
    <section class="card">
      <div class="card-head">
        <h2>监护绑定</h2>
        <span class="hint">凭孩子端生成的 6 位码绑定，需孩子确认后生效</span>
      </div>

      <div class="bind-row">
        <el-input v-model="bindInput" placeholder="输入孩子端的绑定码" maxlength="12" style="max-width: 220px" />
        <el-select v-model="relation" style="width: 110px">
          <el-option label="母亲" value="MOTHER" />
          <el-option label="父亲" value="FATHER" />
          <el-option label="其他监护人" value="OTHER" />
        </el-select>
        <el-button type="primary" size="small" @click="bind">绑定</el-button>
      </div>

      <!-- 我监护的孩子（我是家长） -->
      <div class="sub-head">我监护的孩子</div>
      <div v-if="!bindings.children?.length" class="empty">还没有绑定孩子。</div>
      <div v-else class="bindings">
        <div v-for="b in bindings.children" :key="v(b, 'id')" class="binding">
          <div class="binding-main">
            <span class="child">{{ v(b, 'child_nickname') || v(b, 'childNickname') || ('用户 #' + v(b, 'child_id')) }}</span>
            <el-tag size="small" :type="v(b, 'state') === 'ACTIVE' ? 'success' : 'info'" effect="plain">
              {{ v(b, 'state') === 'ACTIVE' ? '已生效' : (v(b, 'state') === 'PENDING' ? '待确认' : v(b, 'state')) }}
            </el-tag>
            <span class="relation">{{ v(b, 'relation') }}</span>
          </div>
          <div class="binding-ops">
            <el-button
              v-if="v(b, 'state') === 'PENDING'"
              size="small"
              type="primary"
              @click="confirmBind(Number(v(b, 'id')))"
            >确认</el-button>
            <el-button
              v-if="v(b, 'state') === 'ACTIVE'"
              size="small"
              @click="view(Number(v(b, 'child_id')))"
            >查看状态</el-button>
            <el-button
              v-if="v(b, 'state') === 'ACTIVE'"
              size="small"
              @click="openLimit(Number(v(b, 'child_id')), v(b, 'daily_limit_min'))"
            >设置限额</el-button>
            <el-button text size="small" @click="revoke(Number(v(b, 'id')))">解除</el-button>
          </div>
        </div>
      </div>

      <!-- 我的监护人（我是孩子） -->
      <template v-if="bindings.guardians?.length">
        <div class="sub-head">我的监护人</div>
        <div class="bindings">
          <div v-for="g in bindings.guardians" :key="v(g, 'id')" class="binding">
            <div class="binding-main">
              <span class="child">{{ v(g, 'guardian_nickname') || v(g, 'guardianNickname') || ('用户 #' + v(g, 'guardian_id')) }}</span>
              <el-tag size="small" :type="v(g, 'state') === 'ACTIVE' ? 'success' : 'info'" effect="plain">
                {{ v(g, 'state') === 'ACTIVE' ? '已生效' : '待确认' }}
              </el-tag>
              <span class="relation">{{ v(g, 'relation') }}</span>
            </div>
          </div>
        </div>
      </template>
    </section>

    <!-- 孩子状态概览 -->
    <section v-if="overview" class="card">
      <div class="card-head">
        <h2>近 7 天状态</h2>
        <span class="hint">{{ overview.from }} ~ {{ overview.to }}</span>
      </div>

      <el-alert
        v-if="overview.riskAlert"
        :title="overview.riskNote"
        type="warning"
        :closable="false"
        show-icon
      />

      <div class="limit-grid">
        <div class="limit-item"><b>{{ overview.avgMood ?? '—' }}</b><span>平均心情 /10</span></div>
        <div class="limit-item"><b>{{ overview.recordDays ?? 0 }}</b><span>记录天数</span></div>
        <div class="limit-item"><b>{{ overview.streak ?? 0 }}</b><span>连续天数</span></div>
      </div>

      <div class="trend">
        <div v-for="d in overview.moodTrend ?? []" :key="d.date" class="trend-cell">
          <span class="trend-score">{{ d.score }}</span>
          <span class="trend-dot" :style="{ background: d.color || 'var(--tide-border)' }" />
          <span class="trend-date">{{ String(d.date).slice(5) }}</span>
        </div>
        <div v-if="!(overview.moodTrend ?? []).length" class="empty">这 7 天没有记录。</div>
      </div>

      <p class="privacy">{{ overview.privacy }}</p>
    </section>

    <!-- 申诉记录 -->
    <section v-if="appeals.length" class="card">
      <div class="card-head"><h2>我的申诉</h2></div>
      <div class="appeals">
        <div v-for="a in appeals" :key="v(a, 'id')" class="appeal">
          <div>
            <span class="appeal-type">{{ v(a, 'type') }}</span>
            <span class="appeal-content">{{ v(a, 'content') }}</span>
          </div>
          <el-tag size="small" effect="plain">{{ APPEAL_STATE[v(a, 'state')] || v(a, 'state') }}</el-tag>
        </div>
      </div>
    </section>

    <el-dialog v-model="limitDialog" title="设置每日可用时长" width="360px">
      <el-slider v-model="limitValue" :min="15" :max="240" :step="15" show-input />
      <p class="hint">到时后仅限制新增记录，已有数据与求助入口不受影响。</p>
      <template #footer>
        <el-button @click="limitDialog = false">取消</el-button>
        <el-button type="primary" @click="saveLimit">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="appealDialog" title="提交申诉" width="420px">
      <el-form label-width="76px">
        <el-form-item label="类型">
          <el-select v-model="appealForm.type">
            <el-option label="时长限制" value="TIME_LIMIT" />
            <el-option label="宵禁" value="CURFEW" />
            <el-option label="绑定关系" value="BINDING" />
            <el-option label="其他" value="OTHER" />
          </el-select>
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="appealForm.content" type="textarea" :rows="3" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="appealDialog = false">取消</el-button>
        <el-button type="primary" @click="submitAppeal">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 14px; }
.head { display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap; }
h1 { font-size: 20px; margin: 0; color: var(--tide-text); }
.sub { margin: 4px 0 0; color: var(--tide-text-muted); font-size: var(--tide-font-sm); }
.hint { font-size: 11px; color: var(--tide-text-muted); line-height: 1.7; }

.card { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 14px; padding: 16px; display: flex; flex-direction: column; gap: 12px; }
.card-head { display: flex; align-items: baseline; gap: 10px; }
.card-head h2 { font-size: 14px; margin: 0; color: var(--tide-text); }

.limit-grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(110px, 1fr)); gap: 10px; }
.limit-item { background: color-mix(in srgb, var(--tide-primary) 5%, transparent);
  border-radius: 10px; padding: 12px; text-align: center; }
.limit-item b { display: block; font-size: 20px; color: var(--tide-primary); }
.limit-item span { font-size: 11px; color: var(--tide-text-muted); }

.row { display: flex; gap: 8px; flex-wrap: wrap; }
.code-box { border: 1px dashed var(--tide-primary); border-radius: 12px; padding: 14px; text-align: center; }
.code { font-size: 30px; letter-spacing: 8px; font-weight: 700; color: var(--tide-primary);
  font-family: ui-monospace, monospace; }
.code-box p { margin: 6px 0 0; font-size: 11px; color: var(--tide-text-muted); }

.sub-head { font-size: 12px; color: var(--tide-text-muted); margin-top: 4px; }
.bind-row { display: flex; gap: 8px; flex-wrap: wrap; align-items: center; }
.bindings, .appeals { display: flex; flex-direction: column; gap: 8px; }
.binding { display: flex; justify-content: space-between; align-items: center; gap: 10px;
  padding: 10px 12px; border: 1px solid var(--tide-border); border-radius: 10px; flex-wrap: wrap; }
.binding-main { display: flex; align-items: center; gap: 8px; font-size: 13px; color: var(--tide-text); }
.relation { font-size: 11px; color: var(--tide-text-muted); }
.binding-ops { display: flex; gap: 4px; flex-wrap: wrap; }

.trend { display: flex; gap: 8px; overflow-x: auto; padding: 4px 0; }
.trend-cell { display: flex; flex-direction: column; align-items: center; gap: 4px; min-width: 40px; }
.trend-score { font-size: 12px; color: var(--tide-text); }
.trend-dot { width: 14px; height: 14px; border-radius: 50%; }
.trend-date { font-size: 10px; color: var(--tide-text-muted); }

.privacy { font-size: 11px; line-height: 1.7; color: var(--tide-text-muted);
  border-top: 1px dashed var(--tide-border); padding-top: 10px; margin: 0; }
.appeal { display: flex; justify-content: space-between; align-items: center; gap: 10px;
  padding: 8px 12px; border: 1px solid var(--tide-border); border-radius: 10px; font-size: 12px; }
.appeal-type { color: var(--tide-primary); margin-right: 8px; }
.appeal-content { color: var(--tide-text); }
.empty { font-size: 13px; color: var(--tide-text-muted); }
</style>
