<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '@/api'

/**
 * FR-61 提示词版本管理 / FR-62 知识库维护 / FR-63 审核队列 / FR-64 审计日志。
 *
 * 管理端的底线：所有写操作都会落审计（后端已做），所以这里每次改动后都提示操作人。
 * 提示词做成「版本 + 启用」而不是直接编辑：线上回答出了问题要能回到上一版，
 * 直接改会把「之前那版长什么样」永久丢掉。
 */

const tab = ref<'prompt' | 'kb' | 'review' | 'audit'>('prompt')
const loading = ref(false)

const scene = ref('CHAT')
const prompts = ref<any[]>([])
const SCENES = [
  { key: 'CHAT', label: 'AI 对话' },
  { key: 'CHAT_MINOR', label: '未成年对话' },
  { key: 'SUGGEST', label: '建议生成' },
  { key: 'WEEKLY', label: '周报' }
]

const promptDialog = ref(false)
const promptForm = ref({ content: '', note: '' })

const bases = ref<any[]>([])
const activeBase = ref<any>(null)
const chunks = ref<any[]>([])
const chunkText = ref('')
const baseDialog = ref(false)
const baseForm = ref({ title: '', category: 'PSYCHOEDU' })

const queue = ref<any>({ appeals: [], students: [] })

const audit = ref<any>({ adminLogs: [], safetyEvents: [], aiAudits: [], summary: null })
const auditLevel = ref<number | undefined>(undefined)
const auditFrom = ref('')
const auditTo = ref('')

const pendingCount = computed(() =>
  (queue.value.appeals?.length ?? 0) + (queue.value.students?.length ?? 0))

async function loadPrompts() {
  loading.value = true
  try {
    prompts.value = await adminApi.prompts(scene.value)
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function loadBases() {
  loading.value = true
  try {
    bases.value = await adminApi.bases()
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function openBase(b: any) {
  activeBase.value = b
  try {
    chunks.value = await adminApi.chunks(b.id)
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  }
}

async function loadQueue() {
  loading.value = true
  try {
    queue.value = await adminApi.reviewQueue()
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function loadAudit() {
  loading.value = true
  try {
    audit.value = await adminApi.audit({
      level: auditLevel.value,
      from: auditFrom.value || undefined,
      to: auditTo.value || undefined
    })
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function createPrompt() {
  if (promptForm.value.content.trim().length < 20) {
    ElMessage.warning('提示词太短了，至少 20 字')
    return
  }
  try {
    await adminApi.createPrompt({
      scene: scene.value,
      content: promptForm.value.content.trim(),
      note: promptForm.value.note || null
    })
    ElMessage.success('已创建新版本（未启用）')
    promptDialog.value = false
    promptForm.value = { content: '', note: '' }
    await loadPrompts()
  } catch (e: any) {
    ElMessage.error(e?.message || '创建失败')
  }
}

async function enable(p: any) {
  try {
    await ElMessageBox.confirm(
      '启用后新请求立即使用这一版，线上行为会变。确认？',
      '启用版本',
      { type: 'warning' }
    )
  } catch {
    return
  }
  try {
    await adminApi.enablePrompt(Number(p.id), scene.value)
    ElMessage.success('已启用')
    await loadPrompts()
  } catch (e: any) {
    ElMessage.error(e?.message || '启用失败')
  }
}

async function createBase() {
  if (!baseForm.value.title.trim()) {
    ElMessage.warning('填写标题')
    return
  }
  try {
    await adminApi.createBase(baseForm.value.title.trim(), baseForm.value.category)
    ElMessage.success('已创建')
    baseDialog.value = false
    baseForm.value = { title: '', category: 'PSYCHOEDU' }
    await loadBases()
  } catch (e: any) {
    ElMessage.error(e?.message || '创建失败')
  }
}

async function addChunk() {
  if (!activeBase.value || chunkText.value.trim().length < 10) {
    ElMessage.warning('切片内容至少 10 字')
    return
  }
  try {
    await adminApi.addChunk(Number(activeBase.value.id), chunkText.value.trim())
    chunkText.value = ''
    ElMessage.success('已添加')
    await openBase(activeBase.value)
  } catch (e: any) {
    ElMessage.error(e?.message || '添加失败')
  }
}

async function removeChunk(c: any) {
  try {
    await ElMessageBox.confirm('删除这段切片？检索将不再命中它。', '确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await adminApi.removeChunk(Number(c.id), Number(activeBase.value.id))
    await openBase(activeBase.value)
  } catch (e: any) {
    ElMessage.error(e?.message || '删除失败')
  }
}

async function reviewAppeal(a: any, approve: boolean) {
  try {
    await adminApi.reviewAppeal(Number(a.id), approve, approve ? '符合放宽条件' : '不符合放宽条件')
    ElMessage.success('已处理')
    await loadQueue()
  } catch (e: any) {
    ElMessage.error(e?.message || '处理失败')
  }
}

async function reviewStudent(s: any, approve: boolean) {
  try {
    await adminApi.reviewStudent(Number(s.id), approve, approve ? '材料齐全' : '材料不足')
    ElMessage.success('已处理')
    await loadQueue()
  } catch (e: any) {
    ElMessage.error(e?.message || '处理失败')
  }
}

function switchTab(t: typeof tab.value) {
  tab.value = t
  if (t === 'prompt') loadPrompts()
  else if (t === 'kb') loadBases()
  else if (t === 'review') loadQueue()
  else loadAudit()
}

onMounted(() => {
  loadPrompts()
  loadQueue()
})
</script>

<template>
  <div class="page">
    <header class="head">
      <div>
        <h1>管理端</h1>
        <p class="sub">提示词版本、知识库、审核与审计 —— 所有写操作都会留痕</p>
      </div>
      <el-radio-group :model-value="tab" size="small" @update:model-value="switchTab($event as any)">
        <el-radio-button label="prompt">提示词</el-radio-button>
        <el-radio-button label="kb">知识库</el-radio-button>
        <el-radio-button label="review">审核 {{ pendingCount ? '(' + pendingCount + ')' : '' }}</el-radio-button>
        <el-radio-button label="audit">审计</el-radio-button>
      </el-radio-group>
    </header>

    <!-- 提示词 -->
    <template v-if="tab === 'prompt'">
      <div class="row">
        <el-radio-group :model-value="scene" size="small" @update:model-value="(v: any) => { scene = v; loadPrompts() }">
          <el-radio-button v-for="s in SCENES" :key="s.key" :label="s.key">{{ s.label }}</el-radio-button>
        </el-radio-group>
        <el-button type="primary" size="small" @click="promptDialog = true">新建版本</el-button>
      </div>

      <div v-loading="loading" class="list">
        <div v-for="p in prompts" :key="p.id" class="item">
          <div class="item-head">
            <b>v{{ p.version }}</b>
            <el-tag v-if="p.enabled" size="small" type="success" effect="plain">生效中</el-tag>
            <span class="muted">{{ p.note || '无备注' }}</span>
            <span class="time">{{ String(p.createdAt || p.created_at || '').slice(0, 16) }}</span>
          </div>
          <pre class="prompt-body">{{ p.content }}</pre>
          <div class="item-ops">
            <el-button v-if="!p.enabled" size="small" @click="enable(p)">启用此版本</el-button>
            <span v-else class="muted">当前线上使用的就是这一版</span>
          </div>
        </div>
        <div v-if="!prompts.length && !loading" class="empty">这个场景还没有提示词版本。</div>
      </div>
    </template>

    <!-- 知识库 -->
    <template v-else-if="tab === 'kb'">
      <div class="row">
        <el-button type="primary" size="small" @click="baseDialog = true">新建知识库</el-button>
        <span class="muted">切片是检索的最小单位，一段讲一件事效果最好</span>
      </div>

      <div class="kb-layout">
        <div v-loading="loading" class="bases">
          <div
            v-for="b in bases"
            :key="b.id"
            class="base"
            :class="{ active: activeBase && activeBase.id === b.id }"
            @click="openBase(b)"
          >
            <b>{{ b.title }}</b>
            <span class="muted">{{ b.category }} · {{ b.chunkCount ?? b.chunk_count ?? 0 }} 段</span>
          </div>
          <div v-if="!bases.length" class="empty">还没有知识库。</div>
        </div>

        <div v-if="activeBase" class="chunks">
          <div class="chunks-head">
            <b>{{ activeBase.title }}</b>
            <span class="muted">{{ chunks.length }} 段</span>
          </div>
          <div class="chunk-list">
            <div v-for="c in chunks" :key="c.id" class="chunk">
              <span class="idx">#{{ c.chunkNo ?? c.chunk_no }}</span>
              <p>{{ c.content }}</p>
              <el-button text size="small" @click="removeChunk(c)">删除</el-button>
            </div>
            <div v-if="!chunks.length" class="empty">这个知识库还没有切片。</div>
          </div>
          <div class="add-chunk">
            <el-input
              v-model="chunkText"
              type="textarea"
              :rows="3"
              maxlength="1000"
              show-word-limit
              placeholder="粘贴一段原文，建议 100~300 字，讲清一个点"
            />
            <el-button type="primary" size="small" @click="addChunk">添加切片</el-button>
          </div>
        </div>
      </div>
    </template>

    <!-- 审核 -->
    <template v-else-if="tab === 'review'">
      <div v-loading="loading" class="list">
        <section class="card">
          <h2>申诉（{{ queue.appeals?.length ?? 0 }}）</h2>
          <div v-if="!queue.appeals?.length" class="empty">没有待处理申诉。</div>
          <div v-for="a in queue.appeals" :key="a.id" class="review-item">
            <div class="review-main">
              <div class="review-title">
                <el-tag size="small" effect="plain">{{ a.type }}</el-tag>
                <span>用户 #{{ a.userId ?? a.user_id }}</span>
              </div>
              <p>{{ a.content }}</p>
            </div>
            <div class="review-ops">
              <el-button size="small" type="primary" @click="reviewAppeal(a, true)">通过</el-button>
              <el-button size="small" @click="reviewAppeal(a, false)">驳回</el-button>
            </div>
          </div>
        </section>

        <section class="card">
          <h2>学生认证（{{ queue.students?.length ?? 0 }}）</h2>
          <div v-if="!queue.students?.length" class="empty">没有待审核的学生认证。</div>
          <div v-for="s in queue.students" :key="s.id" class="review-item">
            <div class="review-main">
              <div class="review-title">
                <span>{{ s.school }}</span>
                <span class="muted">{{ s.studentNo ?? s.student_no }}</span>
                <span class="muted">{{ s.enrollYear ?? s.enroll_year }}–{{ s.graduateYear ?? s.graduate_year }}</span>
              </div>
            </div>
            <div class="review-ops">
              <el-button size="small" type="primary" @click="reviewStudent(s, true)">通过</el-button>
              <el-button size="small" @click="reviewStudent(s, false)">驳回</el-button>
            </div>
          </div>
        </section>
      </div>
    </template>

    <!-- 审计 -->
    <template v-else>
      <div class="row">
        <el-select v-model="auditLevel" placeholder="全部级别" clearable style="width: 130px">
          <el-option :value="1" label="1 一般" />
          <el-option :value="2" label="2 重要" />
          <el-option :value="3" label="3 敏感" />
        </el-select>
        <el-date-picker v-model="auditFrom" type="date" value-format="YYYY-MM-DD" placeholder="开始日期" />
        <el-date-picker v-model="auditTo" type="date" value-format="YYYY-MM-DD" placeholder="结束日期" />
        <el-button size="small" type="primary" @click="loadAudit">查询</el-button>
        <span class="muted">{{ audit.from ? String(audit.from).slice(0, 10) + ' ~ ' + String(audit.to).slice(0, 10) : '' }}</span>
      </div>

      <div v-loading="loading" class="audit-wrap">
        <el-alert
          v-if="audit.masking"
          :title="audit.masking"
          type="info"
          :closable="false"
          show-icon
        />

        <div v-if="audit.summary" class="summary">
          <div class="sum-item"><b>{{ audit.summary.users ?? '—' }}</b><span>用户数</span></div>
          <div class="sum-item"><b>{{ audit.summary.moodRecords ?? '—' }}</b><span>心情记录</span></div>
          <div class="sum-item"><b>{{ audit.summary.openSafetyEvents ?? '—' }}</b><span>未处置安全事件</span></div>
        </div>

        <section class="audit-block">
          <h3>管理操作（{{ (audit.adminLogs ?? []).length }}）</h3>
          <table class="audit">
            <thead>
              <tr><th>时间</th><th>管理员</th><th>动作</th><th>对象</th><th>详情</th><th>IP</th></tr>
            </thead>
            <tbody>
              <tr v-for="(a, i) in audit.adminLogs ?? []" :key="i">
                <td class="time">{{ String(a.createdAt || a.created_at || '').slice(0, 19) }}</td>
                <td>{{ a.adminId ?? a.admin_id }}</td>
                <td class="action">{{ a.action }}</td>
                <td class="muted">{{ a.target }}</td>
                <td class="detail">{{ a.detail }}</td>
                <td class="muted">{{ a.ip }}</td>
              </tr>
            </tbody>
          </table>
          <div v-if="!(audit.adminLogs ?? []).length" class="empty">这段时间没有管理操作记录。</div>
        </section>

        <section class="audit-block">
          <h3>安全事件（{{ (audit.safetyEvents ?? []).length }}）</h3>
          <table class="audit">
            <thead>
              <tr><th>时间</th><th>用户</th><th>等级</th><th>命中</th><th>状态</th></tr>
            </thead>
            <tbody>
              <tr v-for="(e, i) in audit.safetyEvents ?? []" :key="i">
                <td class="time">{{ String(e.createdAt || e.created_at || '').slice(0, 19) }}</td>
                <td>{{ e.userId ?? e.user_id }}</td>
                <td><el-tag size="small" :type="Number(e.level) >= 2 ? 'danger' : 'warning'" effect="plain">
                  {{ e.level }}</el-tag></td>
                <td class="muted">{{ e.keyword || e.trigger }}</td>
                <td class="muted">{{ e.state || e.status }}</td>
              </tr>
            </tbody>
          </table>
          <div v-if="!(audit.safetyEvents ?? []).length" class="empty">没有命中安全事件。</div>
        </section>

        <section class="audit-block">
          <h3>AI 调用审计（{{ (audit.aiAudits ?? []).length }}）</h3>
          <table class="audit">
            <thead>
              <tr><th>时间</th><th>用户</th><th>场景</th><th>耗时</th><th>结果</th></tr>
            </thead>
            <tbody>
              <tr v-for="(a, i) in audit.aiAudits ?? []" :key="i">
                <td class="time">{{ String(a.createdAt || a.created_at || '').slice(0, 19) }}</td>
                <td>{{ a.userId ?? a.user_id }}</td>
                <td class="action">{{ a.scene }}</td>
                <td class="muted">{{ a.latencyMs ?? a.latency_ms }} ms</td>
                <td class="muted">{{ a.status || a.result }}</td>
              </tr>
            </tbody>
          </table>
          <div v-if="!(audit.aiAudits ?? []).length" class="empty">没有 AI 调用记录。</div>
        </section>
      </div>
    </template>

    <el-dialog v-model="promptDialog" title="新建提示词版本" width="560px">
      <el-form label-width="60px">
        <el-form-item label="场景">
          <el-tag effect="plain">{{ scene }}</el-tag>
        </el-form-item>
        <el-form-item label="内容">
          <el-input v-model="promptForm.content" type="textarea" :rows="10" maxlength="4000" show-word-limit />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="promptForm.note" maxlength="128" placeholder="这版改了什么，方便回滚时判断" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="promptDialog = false">取消</el-button>
        <el-button type="primary" @click="createPrompt">创建</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="baseDialog" title="新建知识库" width="400px">
      <el-form label-width="70px">
        <el-form-item label="标题">
          <el-input v-model="baseForm.title" maxlength="128" />
        </el-form-item>
        <el-form-item label="分类">
          <el-select v-model="baseForm.category">
            <el-option label="心理教育" value="PSYCHOEDU" />
            <el-option label="技巧方法" value="SKILL" />
            <el-option label="危机应对" value="CRISIS" />
            <el-option label="常见问题" value="FAQ" />
          </el-select>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="baseDialog = false">取消</el-button>
        <el-button type="primary" @click="createBase">创建</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 14px; }
.head { display: flex; justify-content: space-between; align-items: flex-end; gap: 12px; flex-wrap: wrap; }
h1 { font-size: 20px; margin: 0; color: var(--tide-text); }
.sub { margin: 4px 0 0; color: var(--tide-text-muted); font-size: var(--tide-font-sm); }
.row { display: flex; align-items: center; gap: 10px; flex-wrap: wrap; }
.muted { font-size: 11px; color: var(--tide-text-muted); }
.time { font-size: 11px; color: var(--tide-text-muted); margin-left: auto; }

.list { display: flex; flex-direction: column; gap: 10px; }
.item, .card { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 12px; padding: 14px; }
.item-head { display: flex; align-items: center; gap: 8px; margin-bottom: 8px; }
.item-head b { font-size: 13px; color: var(--tide-text); }
.prompt-body { margin: 0; padding: 10px; border-radius: 8px; font-size: 11px; line-height: 1.7;
  white-space: pre-wrap; word-break: break-word; color: var(--tide-text);
  background: color-mix(in srgb, var(--tide-primary) 4%, transparent); max-height: 220px; overflow: auto; }
.item-ops { margin-top: 8px; display: flex; justify-content: flex-end; }

.kb-layout { display: grid; grid-template-columns: 220px 1fr; gap: 12px; align-items: start; }
.bases { display: flex; flex-direction: column; gap: 6px; }
.base { padding: 10px 12px; border: 1px solid var(--tide-border); border-radius: 10px;
  cursor: pointer; display: flex; flex-direction: column; gap: 2px; }
.base b { font-size: 13px; color: var(--tide-text); }
.base.active { border-color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 6%, transparent); }
.chunks { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 12px; padding: 14px; display: flex; flex-direction: column; gap: 10px; }
.chunks-head { display: flex; align-items: baseline; gap: 10px; }
.chunks-head b { font-size: 14px; color: var(--tide-text); }
.chunk-list { display: flex; flex-direction: column; gap: 8px; max-height: 420px; overflow: auto; }
.chunk { border: 1px solid var(--tide-border); border-radius: 10px; padding: 10px; }
.chunk p { margin: 4px 0; font-size: 12px; line-height: 1.75; color: var(--tide-text); }
.idx { font-size: 10px; color: var(--tide-primary); }
.add-chunk { display: flex; flex-direction: column; gap: 8px; align-items: flex-end; }

.card h2 { font-size: 13px; margin: 0 0 10px; color: var(--tide-text); }
.review-item { display: flex; justify-content: space-between; gap: 10px; padding: 10px 0;
  border-top: 1px solid color-mix(in srgb, var(--tide-border) 60%, transparent); }
.review-main { min-width: 0; }
.review-title { display: flex; align-items: center; gap: 8px; font-size: 12px; color: var(--tide-text); }
.review-main p { margin: 4px 0 0; font-size: 12px; line-height: 1.7; color: var(--tide-text-muted); }
.review-ops { display: flex; gap: 6px; flex: none; }

.audit { width: 100%; border-collapse: collapse; font-size: 11px; }
.audit th { text-align: left; padding: 6px 8px; color: var(--tide-text-muted); font-weight: 500;
  border-bottom: 1px solid var(--tide-border); }
.audit td { padding: 6px 8px; border-bottom: 1px solid color-mix(in srgb, var(--tide-border) 50%, transparent);
  color: var(--tide-text); vertical-align: top; }
.action { color: var(--tide-primary); white-space: nowrap; }
.detail { max-width: 280px; word-break: break-word; color: var(--tide-text-muted); }
.empty { font-size: 12px; color: var(--tide-text-muted); padding: 10px 0; }
.audit-wrap { display: flex; flex-direction: column; gap: 12px; }
.audit-block { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 12px; padding: 14px; }
.audit-block h3 { font-size: 13px; margin: 0 0 8px; color: var(--tide-text); }
.summary { display: grid; grid-template-columns: repeat(3, 1fr); gap: 10px; }
.sum-item { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 12px; padding: 12px; text-align: center; }
.sum-item b { display: block; font-size: 18px; color: var(--tide-primary); }
.sum-item span { font-size: 11px; color: var(--tide-text-muted); }

@media (max-width: 720px) {
  .kb-layout { grid-template-columns: 1fr; }
}
</style>
