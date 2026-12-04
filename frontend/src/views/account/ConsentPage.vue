<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { profileApi } from '@/api'
import { useAuthStore } from '@/stores/auth'

/**
 * FR-07 知情同意（隐私政策 + 用户协议）。
 *
 * 关键取舍：未成年人的「监护人同意」必须由监护人本人完成，不能由孩子代填。
 * 因此流程是「孩子提交 → 生成一次性链接 → 监护人打开确认」，
 * 而不是「填个手机号就算同意」。链接 3 天有效、用后即废。
 *
 * 页面文案直接写清「我们收集什么、不收集什么」，不是法务模板堆砌：
 * 用户真正想知道的是「我的日记会不会被别人看到」。
 */

const auth = useAuthStore()
const loading = ref(false)
const status = ref<any>({ needAgree: true, history: [] })
const agreedTerms = ref(false)
const agreedPrivacy = ref(false)
const guardianDialog = ref(false)
const guardianPhone = ref('')
const guardianName = ref('')
const guardianLink = ref('')
const submitting = ref(false)

const needAgree = computed(() => status.value.needAgree)
const isMinor = computed(() => auth.isMinor)

const COLLECT = [
  ['心情记录', '分数、强度、情绪词、备注，你自己写的文字', '用于趋势、建议与报告'],
  ['日记与思维记录', '正文、附件（图片/语音）', '只有你自己能看到，家长与管理员都不展示正文'],
  ['测评结果', '量表得分与分级', '用于纵向对比，不用于诊断'],
  ['使用日志', '登录时间、设备、IP', '仅用于安全审计与异常登录提醒']
]

const NOT_COLLECT = [
  '通讯录、短信、相册（除非你主动上传图片）',
  '精确位置',
  '其它应用的浏览记录',
  '任何用于广告画像的行为数据'
]

async function load() {
  loading.value = true
  try {
    status.value = await profileApi.consentStatus()
    agreedTerms.value = !status.value.needAgree
    agreedPrivacy.value = !status.value.needAgree
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function agree() {
  if (!agreedTerms.value || !agreedPrivacy.value) {
    ElMessage.warning('两项都需要阅读并勾选')
    return
  }
  submitting.value = true
  try {
    await profileApi.consent({
      type: 'TERMS', version: status.value.currentVersion,
      guardianName: null, guardianPhone: null
    })
    await profileApi.consent({
      type: 'PRIVACY', version: status.value.currentVersion,
      guardianName: null, guardianPhone: null
    })
    ElMessage.success('已记录同意')
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '提交失败')
  } finally {
    submitting.value = false
  }
}

async function requestGuardian() {
  if (!/^1[3-9]\d{9}$/.test(guardianPhone.value)) {
    ElMessage.warning('请填写正确的 11 位手机号')
    return
  }
  submitting.value = true
  try {
    const r: any = await profileApi.guardianConsent(guardianPhone.value)
    guardianLink.value = r?.url ? location.origin + r.url : ''
    if (r?.note) ElMessage.success(r.note)
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '生成失败')
  } finally {
    submitting.value = false
  }
}

async function copyLink() {
  try {
    await navigator.clipboard.writeText(guardianLink.value)
    ElMessage.success('链接已复制，请发给监护人')
  } catch {
    ElMessage.warning('复制失败，请手动选中链接')
  }
}

onMounted(load)
</script>

<template>
  <div class="page" v-loading="loading">
    <header class="head">
      <div>
        <h1>知情同意</h1>
        <p class="sub">我们收集什么、怎么用、谁能看到，写在这里</p>
      </div>
      <el-tag :type="needAgree ? 'warning' : 'success'" effect="plain">
        {{ needAgree ? '待确认' : '已同意 v' + status.currentVersion }}
      </el-tag>
    </header>

    <section class="card">
      <h2>我们收集这些</h2>
      <table class="collect">
        <thead>
          <tr><th>类别</th><th>具体内容</th><th>用途</th></tr>
        </thead>
        <tbody>
          <tr v-for="c in COLLECT" :key="c[0]">
            <td class="cat">{{ c[0] }}</td>
            <td>{{ c[1] }}</td>
            <td class="use">{{ c[2] }}</td>
          </tr>
        </tbody>
      </table>
    </section>

    <section class="card">
      <h2>我们不收集这些</h2>
      <ul class="not-collect">
        <li v-for="n in NOT_COLLECT" :key="n">{{ n }}</li>
      </ul>
      <p class="hint">
        另：本系统没有社交功能——没有好友、没有排行榜、没有公开主页。
        你的记录不会因为「别人关注你」而被看到。
      </p>
    </section>

    <section v-if="needAgree" class="card">
      <h2>请阅读并确认</h2>
      <div class="check">
        <el-checkbox v-model="agreedTerms">
          我已阅读并同意《用户协议》（v{{ status.currentVersion }}）
        </el-checkbox>
      </div>
      <div class="check">
        <el-checkbox v-model="agreedPrivacy">
          我已阅读并同意《隐私政策》（v{{ status.currentVersion }}）：数据仅用于提供记录与统计功能，
          不用于广告，不向第三方出售
        </el-checkbox>
      </div>

      <div v-if="isMinor" class="guardian">
        <el-alert
          title="未满 18 周岁需要监护人单独同意"
          type="warning"
          :closable="false"
          show-icon
        />
        <p class="hint">
          我们不能只凭你填一个号码就认为监护人知情。点击下方按钮生成一条一次性链接，
          发给监护人，由监护人本人打开并确认。
        </p>
        <el-button size="small" @click="guardianDialog = true">生成监护人确认链接</el-button>
        <p v-if="status.history?.some((h: any) => h.type === 'GUARDIAN' && !h.agreed)" class="hint pending">
          已有一条待监护人确认的申请，链接 3 天内有效。
        </p>
      </div>

      <el-button type="primary" :loading="submitting" :disabled="!agreedTerms || !agreedPrivacy" @click="agree">
        确认同意
      </el-button>
    </section>

    <section v-if="status.history?.length" class="card">
      <h2>同意记录</h2>
      <div class="history">
        <div v-for="(h, i) in status.history" :key="i" class="hist">
          <span class="hist-type">{{ h.type }}</span>
          <span class="hist-version">v{{ h.version }}</span>
          <span class="hist-state">{{ h.agreed ? '已同意' : '待确认' }}</span>
          <span class="time">{{ String(h.agreedAt || h.createdAt || '').slice(0, 16) }}</span>
        </div>
      </div>
    </section>

    <el-dialog v-model="guardianDialog" title="监护人确认" width="440px">
      <el-form label-width="86px">
        <el-form-item label="监护人姓名">
          <el-input v-model="guardianName" maxlength="32" placeholder="可留空" />
        </el-form-item>
        <el-form-item label="监护人手机">
          <el-input v-model="guardianPhone" maxlength="11" placeholder="11 位手机号" />
        </el-form-item>
      </el-form>
      <el-button type="primary" size="small" :loading="submitting" @click="requestGuardian">
        生成链接
      </el-button>
      <div v-if="guardianLink" class="link-box">
        <el-input :model-value="guardianLink" readonly />
        <el-button size="small" @click="copyLink">复制</el-button>
      </div>
      <p class="hint">链接 3 天内有效，且只能使用一次。</p>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 14px; max-width: 760px; }
.head { display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap; }
h1 { font-size: 20px; margin: 0; color: var(--tide-text); }
.sub { margin: 4px 0 0; color: var(--tide-text-muted); font-size: var(--tide-font-sm); }

.card { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 14px; padding: 16px; display: flex; flex-direction: column; gap: 10px; }
.card h2 { font-size: 14px; margin: 0; color: var(--tide-text); }

.collect { width: 100%; border-collapse: collapse; font-size: 12px; }
.collect th { text-align: left; padding: 6px 8px; color: var(--tide-text-muted); font-weight: 500;
  border-bottom: 1px solid var(--tide-border); }
.collect td { padding: 8px; border-bottom: 1px solid color-mix(in srgb, var(--tide-border) 60%, transparent);
  line-height: 1.7; color: var(--tide-text); vertical-align: top; }
.cat { color: var(--tide-primary); white-space: nowrap; }
.use { color: var(--tide-text-muted); font-size: 11px; }

.not-collect { margin: 0; padding-left: 18px; display: flex; flex-direction: column; gap: 6px; }
.not-collect li { font-size: 13px; color: var(--tide-text); }
.hint { font-size: 12px; line-height: 1.75; color: var(--tide-text-muted); margin: 0; }
.hint.pending { color: var(--tide-warn); }

.check { margin: 2px 0; }
.check :deep(.el-checkbox__label) { font-size: 13px; line-height: 1.7; white-space: normal; }

.guardian { display: flex; flex-direction: column; gap: 8px; align-items: flex-start;
  padding: 12px; border-radius: 12px; background: color-mix(in srgb, var(--tide-warn) 8%, transparent); }

.history { display: flex; flex-direction: column; gap: 6px; }
.hist { display: flex; gap: 12px; font-size: 12px; color: var(--tide-text-muted);
  padding: 6px 0; border-bottom: 1px dashed var(--tide-border); }
.hist-type { color: var(--tide-primary); min-width: 70px; }
.hist-state { color: var(--tide-text); }
.time { margin-left: auto; }

.link-box { display: flex; gap: 8px; margin-top: 10px; }
</style>
