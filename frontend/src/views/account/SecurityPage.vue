<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { profileApi } from '@/api'
import { useAuthStore } from '@/stores/auth'
import { useRouter } from 'vue-router'

/**
 * FR-04 实名 / FR-05 改密 / FR-08 设备 / FR-09 数据导出 / FR-10 注销。
 *
 * 三处刻意的「不友好」，都是有原因的：
 * 1. 实名只显示脱敏姓名与年龄组，不显示证件号——数据库里也只有 SHA-256 摘要，
 *    前端拿不到原文，页面就不该假装能展示。
 * 2. 改密需要短信验证码，不是只验旧密码。手机丢了但密码还在的场景，
 *    仅凭旧密码就能改密等于丢掉唯一的找回凭据。
 * 3. 注销要求手输 DELETE。这是不可逆操作，手输的成本远低于误点。
 */

const auth = useAuthStore()
const router = useRouter()

const loading = ref(false)
const verify = ref<any>({ verifyStatus: 'UNVERIFIED' })
const devices = ref<any[]>([])
const exports = ref<any[]>([])
const deletion = ref<any>({ pending: false })

const verifyDialog = ref(false)
const verifyForm = ref({ realName: '', idCard: '' })

const pwdDialog = ref(false)
const pwdForm = ref({ oldPassword: '', newPassword: '', confirmPassword: '', code: '' })
const pwdSending = ref(false)
const pwdCountdown = ref(0)
let pwdTimer: any = null

const delDialog = ref(false)
const delForm = ref({ reason: '', confirm: '' })

const verified = computed(() => verify.value.verifyStatus === 'VERIFIED')
const AGE_TEXT: Record<string, string> = {
  UNDER14: '14 岁以下', '14_17': '14~17 岁', '18_25': '18~25 岁',
  '26_40': '26~40 岁', '41_60': '41~60 岁', ABOVE60: '60 岁以上', UNKNOWN: '未认证'
}

async function load() {
  loading.value = true
  try {
    const [v, d, e, del] = await Promise.all([
      profileApi.verifyStatus(), profileApi.devices(),
      profileApi.exports(), profileApi.deletion()
    ])
    verify.value = v ?? {}
    devices.value = d ?? []
    exports.value = e ?? []
    deletion.value = del ?? {}
  } catch (err: any) {
    ElMessage.error(err?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

async function submitVerify() {
  if (!verifyForm.value.realName.trim() || !verifyForm.value.idCard.trim()) {
    ElMessage.warning('姓名与证件号都要填')
    return
  }
  try {
    const r: any = await profileApi.verify(verifyForm.value.realName.trim(), verifyForm.value.idCard.trim().toUpperCase())
    ElMessage.success('认证通过')
    verifyDialog.value = false
    verifyForm.value = { realName: '', idCard: '' }
    verify.value = { ...verify.value, ...r }
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '认证失败')
  }
}

/** 改密验证码走 /account/password/code：库里手机号是密文，前端拿不到明文 */
async function sendPwdCode() {
  if (pwdCountdown.value > 0) return
  pwdSending.value = true
  try {
    const r: any = await profileApi.passwordCode()
    if (r?.devCode) ElMessage.success(`开发模式验证码：${r.devCode}`)
    else ElMessage.success(r?.note || '验证码已发送')
    pwdCountdown.value = 60
    pwdTimer = setInterval(() => {
      pwdCountdown.value -= 1
      if (pwdCountdown.value <= 0) clearInterval(pwdTimer)
    }, 1000)
  } catch (e: any) {
    ElMessage.error(e?.message || '发送失败')
  } finally {
    pwdSending.value = false
  }
}

async function submitPwd() {
  const f = pwdForm.value
  if (f.newPassword !== f.confirmPassword) {
    ElMessage.warning('两次输入的新密码不一致')
    return
  }
  try {
    await profileApi.changePassword({
      oldPassword: f.oldPassword, newPassword: f.newPassword,
      confirmPassword: f.confirmPassword, code: f.code
    })
    ElMessage.success('密码已修改，其它设备已下线，请重新登录')
    pwdDialog.value = false
    await auth.logout()
    router.replace({ name: 'login' })
  } catch (e: any) {
    ElMessage.error(e?.message || '修改失败')
  }
}

async function revoke(id: number) {
  try {
    await profileApi.revokeDevice(id)
    ElMessage.success('已下线该设备')
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '操作失败')
  }
}

async function revokeOthers() {
  try {
    await ElMessageBox.confirm('其它设备上的登录会立即失效，当前设备保留。', '确认', { type: 'warning' })
  } catch {
    return
  }
  try {
    await profileApi.revokeOthers()
    ElMessage.success('已下线其它设备')
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '操作失败')
  }
}

/**
 * 导出是 ZIP（JSON + 7 份 CSV）。用 fetch 拿 blob 再触发下载，
 * 这样能带上 Bearer 令牌——直接 window.open 不会带 Authorization 头。
 */
async function doExport() {
  try {
    const r: any = await profileApi.exportData()
    if (r?.fileName) {
      ElMessage.success('已生成，开始下载')
      await download(r.fileName)
    } else {
      ElMessage.success('已提交，稍后可在此下载')
    }
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '导出失败')
  }
}

async function download(fileName: string) {
  const token = localStorage.getItem('tide_token') || sessionStorage.getItem('tide_token')
  const res = await fetch(`/api/v1/account/export/${encodeURIComponent(fileName)}`, {
    headers: token ? { Authorization: `Bearer ${token}` } : {}
  })
  if (!res.ok) {
    ElMessage.error('下载失败')
    return
  }
  const blob = await res.blob()
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = fileName
  a.click()
  URL.revokeObjectURL(a.href)
}

async function submitDeletion() {
  if (delForm.value.confirm !== 'DELETE') {
    ElMessage.warning('请输入 DELETE 确认')
    return
  }
  try {
    await profileApi.requestDeletion(delForm.value.reason, delForm.value.confirm)
    ElMessage.success('已申请注销，30 天后生效，期间可随时撤销')
    delDialog.value = false
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '提交失败')
  }
}

async function cancelDeletion() {
  try {
    await profileApi.cancelDeletion()
    ElMessage.success('已撤销注销申请')
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '撤销失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="page" v-loading="loading">
    <header class="head">
      <div>
        <h1>账号与安全</h1>
        <p class="sub">实名、密码、登录设备与数据处置都在这一页</p>
      </div>
    </header>

    <!-- 实名 -->
    <section class="card">
      <div class="card-head">
        <h2>实名认证</h2>
        <el-tag size="small" :type="verified ? 'success' : 'info'" effect="plain">
          {{ verified ? '已认证' : '未认证' }}
        </el-tag>
      </div>
      <template v-if="verified">
        <div class="kv">
          <span>姓名</span><b>{{ verify.maskedName || '—' }}</b>
        </div>
        <div class="kv">
          <span>年龄组</span><b>{{ AGE_TEXT[verify.ageGroup] || verify.ageGroup || '—' }}</b>
        </div>
        <p class="hint">
          证件号只以摘要形式保存，任何页面都无法还原。姓名按「姓 + **」脱敏显示。
        </p>
      </template>
      <template v-else>
        <p class="hint">
          实名用于确认年龄组：14 岁以下与 14~17 岁会自动开启未成年人保护（时长限制与宵禁）。
          认证失败 3 次会锁定 24 小时。
        </p>
        <el-button type="primary" size="small" @click="verifyDialog = true">开始认证</el-button>
      </template>
    </section>

    <!-- 密码 -->
    <section class="card">
      <div class="card-head"><h2>登录密码</h2></div>
      <p class="hint">修改后所有设备立即下线，需要重新登录。</p>
      <el-button size="small" @click="pwdDialog = true">修改密码</el-button>
    </section>

    <!-- 设备 -->
    <section class="card">
      <div class="card-head">
        <h2>登录设备</h2>
        <el-button size="small" text @click="revokeOthers">下线其它设备</el-button>
      </div>
      <div v-if="!devices.length" class="empty">没有记录到登录设备。</div>
      <div v-else class="devices">
        <div v-for="d in devices" :key="d.id" class="device">
          <div class="device-main">
            <span class="device-name">{{ d.deviceName || d.device_name || '未知设备' }}</span>
            <span class="device-ip">{{ d.ip || '—' }}</span>
          </div>
          <div class="device-side">
            <span class="time">{{ String(d.lastActiveAt || d.last_active_at || '').slice(0, 16) }}</span>
            <el-button size="small" text @click="revoke(d.id)">下线</el-button>
          </div>
        </div>
      </div>
    </section>

    <!-- 数据导出 -->
    <section class="card">
      <div class="card-head"><h2>数据导出</h2></div>
      <p class="hint">
        导出为 ZIP：一份完整 JSON + 7 份 CSV（心情、日记、思维记录、测评、睡眠、打卡、附件清单）。
        CSV 带 UTF-8 BOM，Excel 直接打开不乱码。
      </p>
      <el-button size="small" @click="doExport">立即导出</el-button>
      <div v-if="exports.length" class="exports">
        <div v-for="e in exports" :key="e.fileName || e.file_name" class="export-item">
          <span>{{ e.fileName || e.file_name }}</span>
          <span class="time">{{ String(e.createdAt || e.created_at || '').slice(0, 16) }}</span>
          <el-button size="small" text @click="download(e.fileName || e.file_name)">下载</el-button>
        </div>
      </div>
    </section>

    <!-- 注销 -->
    <section class="card danger">
      <div class="card-head"><h2>注销账号</h2></div>
      <template v-if="deletion.pending">
        <el-alert
          :title="`已申请注销，将于 ${String(deletion.effectiveAt || deletion.effective_at || '').slice(0, 10)} 执行`"
          type="warning"
          :closable="false"
          show-icon
        />
        <p class="hint">在此之前随时可以撤销。执行时会物理删除账号与全部记录，不可恢复。</p>
        <el-button size="small" @click="cancelDeletion">撤销注销申请</el-button>
      </template>
      <template v-else>
        <p class="hint">
          提交后有 30 天冷静期，到期由定时任务物理删除。建议先导出数据。
        </p>
        <el-button size="small" type="danger" plain @click="delDialog = true">申请注销</el-button>
      </template>
    </section>

    <el-dialog v-model="verifyDialog" title="实名认证" width="420px">
      <el-form label-width="76px">
        <el-form-item label="真实姓名">
          <el-input v-model="verifyForm.realName" maxlength="32" placeholder="仅保存脱敏结果" />
        </el-form-item>
        <el-form-item label="证件号">
          <el-input v-model="verifyForm.idCard" maxlength="18" placeholder="18 位身份证号" />
        </el-form-item>
      </el-form>
      <p class="hint">
        演示环境只校验 GB 11643 校验位与出生日期，未接入三要素核验。
        提交后证件号立即转为不可逆摘要，原文不落库。
      </p>
      <template #footer>
        <el-button @click="verifyDialog = false">取消</el-button>
        <el-button type="primary" @click="submitVerify">提交</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="pwdDialog" title="修改密码" width="420px">
      <el-form label-width="86px">
        <el-form-item label="当前密码">
          <el-input v-model="pwdForm.oldPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="新密码">
          <el-input v-model="pwdForm.newPassword" type="password" show-password placeholder="8~20 位，含字母与数字" />
        </el-form-item>
        <el-form-item label="确认新密码">
          <el-input v-model="pwdForm.confirmPassword" type="password" show-password />
        </el-form-item>
        <el-form-item label="验证码">
          <div class="code-row">
            <el-input v-model="pwdForm.code" maxlength="6" placeholder="6 位短信验证码" />
            <el-button size="small" :loading="pwdSending" :disabled="pwdCountdown > 0" @click="sendPwdCode">
              {{ pwdCountdown > 0 ? pwdCountdown + 's' : '获取' }}
            </el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="pwdDialog = false">取消</el-button>
        <el-button type="primary" @click="submitPwd">确认修改</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="delDialog" title="申请注销账号" width="420px">
      <p class="hint">
        30 天内可撤销。到期后将物理删除账号、记录、附件与导出文件，无法恢复。
      </p>
      <el-form label-width="76px">
        <el-form-item label="原因">
          <el-input v-model="delForm.reason" type="textarea" :rows="2" maxlength="200" placeholder="可留空" />
        </el-form-item>
        <el-form-item label="确认">
          <el-input v-model="delForm.confirm" placeholder="请输入 DELETE" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="delDialog = false">取消</el-button>
        <el-button type="danger" @click="submitDeletion">提交申请</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 14px; }
.head h1 { font-size: 20px; margin: 0; color: var(--tide-text); }
.sub { margin: 4px 0 0; color: var(--tide-text-muted); font-size: var(--tide-font-sm); }

.card { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 14px; padding: 16px; display: flex; flex-direction: column; gap: 10px; }
.card.danger { border-color: color-mix(in srgb, #C97B7B 40%, var(--tide-border)); }
.card-head { display: flex; align-items: center; gap: 10px; justify-content: space-between; }
.card-head h2 { font-size: 14px; margin: 0; color: var(--tide-text); }
.hint { font-size: 12px; line-height: 1.75; color: var(--tide-text-muted); margin: 0; }

.kv { display: flex; justify-content: space-between; font-size: 13px; color: var(--tide-text-muted); }
.kv b { color: var(--tide-text); font-weight: 500; }

.devices, .exports { display: flex; flex-direction: column; gap: 8px; }
.device, .export-item { display: flex; justify-content: space-between; align-items: center; gap: 10px;
  padding: 9px 12px; border: 1px solid var(--tide-border); border-radius: 10px; font-size: 12px; }
.device-main { display: flex; gap: 10px; color: var(--tide-text); }
.device-ip { color: var(--tide-text-muted); font-size: 11px; }
.device-side { display: flex; align-items: center; gap: 8px; }
.time { font-size: 11px; color: var(--tide-text-muted); }

.code-row { display: flex; gap: 8px; width: 100%; }
.empty { font-size: 13px; color: var(--tide-text-muted); }
</style>
