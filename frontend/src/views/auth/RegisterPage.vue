<script setup lang="ts">
import { ref, computed, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { authApi } from '@/api'

/**
 * 注册页（FR-03）。
 *
 * 需求书的流程是七步：用户名 → 密码 → 确认密码 → 手机号 → 验证码 → 提交 → 跳登录。
 * 页面上按这个顺序排，但校验方式值得说明：
 *
 * 1. **密码规则逐条实时显示，符合变绿、不符合变红**。
 *    只在提交时报「密码不满足要求」的问题是：用户不知道到底差哪一条，
 *    只能反复猜。把四条条件摊开、随输入变色，看一眼就知道该补什么。
 *
 * 2. **确认密码实时比对**，不等提交。打错一个字符时立刻看到提示，
 *    比等提交被拒再回头找错快得多。
 *
 * 3. **验证码有 60 秒倒计时**，与后端频控一致。只在前端禁用按钮不够——
 *    直接调接口仍能绕过，所以后端也拦；前端这层只是让用户知道为什么要等。
 */

const auth = useAuthStore()
const router = useRouter()

const form = ref({ username: '', password: '', confirm: '', phone: '', code: '' })
const loading = ref(false)

/* ---------------- 用户名 ---------------- */

/** 与后端 RegisterDTO 的正则保持一致：4~20 位，中英文、数字、下划线 */
const USERNAME_RE = /^[a-zA-Z0-9_\u4e00-\u9fa5]{4,20}$/

const usernameState = computed(() => {
  if (!form.value.username) return { ok: false, tip: '4~20 位，可用中文、英文、数字、下划线' }
  if (!USERNAME_RE.test(form.value.username)) {
    return { ok: false, tip: '长度需 4~20 位，只能用中文、英文、数字、下划线' }
  }
  return { ok: true, tip: '格式可用' }
})

/* ---------------- 密码 ---------------- */

/**
 * 四条规则与后端 PasswordPolicy 一一对应。
 *
 * 前端这份不是「另一套规则」，而是同一套规则的即时反馈。
 * 若哪天规则变了，两处必须同时改——所以注释里点明对应关系，
 * 避免以后有人只改了一边，出现「前端说可以、后端说不行」。
 */
const pwdRules = computed(() => {
  const p = form.value.password
  return [
    { key: 'len', text: '8~20 位', ok: p.length >= 8 && p.length <= 20 },
    { key: 'letter', text: '包含字母', ok: /[A-Za-z]/.test(p) },
    { key: 'digit', text: '包含数字', ok: /\d/.test(p) },
    { key: 'diff', text: '与用户名不同', ok: !!p && p.toLowerCase() !== form.value.username.toLowerCase() }
  ]
})

const pwdAllOk = computed(() => pwdRules.value.every((r) => r.ok))

/**
 * 强度分档，只做视觉参考，不参与校验。
 *
 * 需求书要求「字母 + 数字」，没要求特殊符号。
 * 但用户若主动加了大小写或符号，这里会显示更强——给正反馈，不给硬性门槛。
 */
const pwdStrength = computed(() => {
  const p = form.value.password
  if (!p || p.length < 8) return { level: 0, text: '', cls: '' }
  let s = 1
  if (p.length >= 12) s++
  if (/[a-z]/.test(p) && /[A-Z]/.test(p)) s++
  if (/\d/.test(p)) s++
  if (/[^A-Za-z0-9]/.test(p)) s++
  const map = [
    { level: 0, text: '', cls: '' },
    { level: 1, text: '弱', cls: 'weak' },
    { level: 2, text: '中', cls: 'fair' },
    { level: 3, text: '强', cls: 'good' },
    { level: 4, text: '很强', cls: 'strong' }
  ]
  return map[Math.min(s, 4)]
})

const confirmState = computed(() => {
  if (!form.value.confirm) return { ok: false, tip: '', show: false }
  const same = form.value.password === form.value.confirm
  return { ok: same, tip: same ? '两次输入一致' : '两次输入不一致', show: true }
})

/* ---------------- 手机号与验证码 ---------------- */

const PHONE_RE = /^1[3-9]\d{9}$/

const phoneState = computed(() => {
  if (!form.value.phone) return { ok: false, tip: '' }
  return PHONE_RE.test(form.value.phone)
    ? { ok: true, tip: '格式正确' }
    : { ok: false, tip: '请输入 11 位手机号，1 开头' }
})

/** 倒计时秒数，>0 时按钮禁用 */
const countdown = ref(0)
let timer: number | undefined

/** 开发模式下后端会回显验证码，直接显示出来省得去翻日志 */
const devCode = ref('')

async function sendCode() {
  if (!PHONE_RE.test(form.value.phone)) {
    ElMessage.warning('请先填写正确的手机号')
    return
  }
  if (countdown.value > 0) return

  try {
    const r = await authApi.sendSms(form.value.phone, 'REGISTER')
    ElMessage.success('验证码已发送')
    // 开发模式：把码填进输入框，否则开发者拿不到
    if (r?.devEcho && r.devCode) {
      devCode.value = r.devCode
      form.value.code = r.devCode
    } else {
      devCode.value = ''
    }
    // 60 秒倒计时，与后端频控一致
    countdown.value = 60
    timer = window.setInterval(() => {
      countdown.value -= 1
      if (countdown.value <= 0) {
        window.clearInterval(timer)
        timer = undefined
      }
    }, 1000)
  } catch {
    // 具体原因（60 秒内重复发送、日上限）由请求层提示，这里不重复
  }
}

onUnmounted(() => {
  if (timer) window.clearInterval(timer)
})

/* ---------------- 提交 ---------------- */

const canSubmit = computed(
  () =>
    usernameState.value.ok &&
    pwdAllOk.value &&
    confirmState.value.ok &&
    PHONE_RE.test(form.value.phone) &&
    /^\d{6}$/.test(form.value.code) &&
    !loading.value
)

async function submit() {
  // 逐项提示而不是一句「表单有误」：用户改起来有明确方向
  if (!usernameState.value.ok) {
    ElMessage.warning('用户名格式不正确')
    return
  }
  if (!pwdAllOk.value) {
    ElMessage.warning('密码还不满足要求，看下方红色项')
    return
  }
  if (!confirmState.value.ok) {
    ElMessage.warning('两次输入的密码不一致')
    return
  }
  if (!PHONE_RE.test(form.value.phone)) {
    ElMessage.warning('手机号格式不正确')
    return
  }
  if (!/^\d{6}$/.test(form.value.code)) {
    ElMessage.warning('请填写 6 位验证码')
    return
  }

  loading.value = true
  try {
    await auth.register({
      username: form.value.username,
      password: form.value.password,
      phone: form.value.phone,
      code: form.value.code
    })
    ElMessage.success('注册成功，正在进入')
    router.replace('/dashboard')
  } catch {
    // 具体错误请求层已提示（用户名/手机号已被注册、验证码不正确等）
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <div class="auth-page">
    <div class="panel">
      <h1>创建账号</h1>
      <p class="sub">数据默认仅你可见，可随时导出或删除</p>

      <el-form label-position="top" @submit.prevent="submit">
        <!-- ① 用户名 -->
        <el-form-item label="用户名">
          <el-input
            v-model="form.username"
            placeholder="4~20 位，中文、英文、数字、下划线"
            size="large"
          />
          <p class="rule" :class="form.username ? (usernameState.ok ? 'ok' : 'bad') : 'idle'">
            {{ form.username ? usernameState.tip : '4~20 位，可用中文、英文、数字、下划线' }}
          </p>
        </el-form-item>

        <!-- ② 密码 + ③ 逐条规则实时变色 -->
        <el-form-item label="密码">
          <el-input
            v-model="form.password"
            type="password"
            placeholder="8~20 位，需同时含字母与数字"
            size="large"
            show-password
          />
          <div v-if="form.password" class="rules">
            <span
              v-for="r in pwdRules"
              :key="r.key"
              class="rule-chip"
              :class="r.ok ? 'ok' : 'bad'"
            >
              {{ r.ok ? '✓' : '✕' }} {{ r.text }}
            </span>
            <span v-if="pwdStrength.text" class="strength" :class="pwdStrength.cls">
              强度 {{ pwdStrength.text }}
            </span>
          </div>
        </el-form-item>

        <!-- ③ 确认密码，实时比对 -->
        <el-form-item label="确认密码">
          <el-input
            v-model="form.confirm"
            type="password"
            placeholder="再输入一次"
            size="large"
            show-password
          />
          <p v-if="confirmState.show" class="rule" :class="confirmState.ok ? 'ok' : 'bad'">
            {{ confirmState.tip }}
          </p>
        </el-form-item>

        <!-- ④ 手机号，必填 -->
        <el-form-item label="手机号">
          <el-input
            v-model="form.phone"
            placeholder="11 位手机号，用于找回密码与实名认证"
            size="large"
            maxlength="11"
          />
          <p v-if="form.phone" class="rule" :class="phoneState.ok ? 'ok' : 'bad'">
            {{ phoneState.tip }}
          </p>
        </el-form-item>

        <!-- ⑤ 验证码 -->
        <el-form-item label="短信验证码">
          <div class="code-row">
            <el-input
              v-model="form.code"
              placeholder="6 位数字"
              size="large"
              maxlength="6"
            />
            <el-button
              size="large"
              :disabled="countdown > 0 || !phoneState.ok"
              @click="sendCode"
            >
              {{ countdown > 0 ? `${countdown} 秒后重发` : '获取验证码' }}
            </el-button>
          </div>
          <p v-if="devCode" class="rule dev">
            开发模式：验证码 {{ devCode }}（已自动填入，同时打印在后端控制台）
          </p>
        </el-form-item>

        <el-button
          type="primary"
          size="large"
          class="submit"
          :loading="loading"
          :disabled="!canSubmit"
          @click="submit"
        >
          注册并登录
        </el-button>
      </el-form>

      <div class="foot">
        <span class="foot-label">已有账号？</span>
        <RouterLink to="/login" class="link-btn">返回登录</RouterLink>
      </div>
    </div>
  </div>
</template>

<style scoped>
.auth-page {
  min-height: 100vh;
  display: grid;
  place-items: center;
  padding: var(--tide-space-4);
  background: radial-gradient(
    circle at 30% 20%,
    color-mix(in srgb, var(--tide-accent) 16%, transparent),
    var(--tide-bg) 60%
  );
}

.panel {
  width: 100%;
  max-width: 400px;
  padding: var(--tide-space-5);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
  box-shadow: 0 12px 40px rgb(0 0 0 / 8%);
}

h1 {
  margin: 0 0 4px;
  font-size: var(--tide-font-xl);
  color: var(--tide-primary);
}

.sub {
  margin: 0 0 var(--tide-space-4);
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

/*
  规则提示统一用这一套颜色：
  ok → 绿，bad → 红，idle → 灰。
  颜色之外还带 ✓ / ✕ 符号：只靠颜色区分对色觉障碍用户不可用，
  符号是第二重信号（这也是无障碍的基本要求，不是可选项）。
*/
.rule {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.5;
}

.rule.ok { color: var(--tide-success); }
.rule.bad { color: var(--tide-danger); }
.rule.idle { color: var(--tide-text-muted); }
.rule.dev {
  color: var(--tide-primary);
  font-weight: 600;
}

.rules {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-top: 6px;
}

.rule-chip {
  padding: 1px 7px;
  border-radius: 4px;
  font-size: 11px;
  line-height: 1.6;
  font-variant-numeric: tabular-nums;
}

.rule-chip.ok {
  color: var(--tide-success);
  background: color-mix(in srgb, var(--tide-success) 14%, transparent);
}

.rule-chip.bad {
  color: var(--tide-danger);
  background: color-mix(in srgb, var(--tide-danger) 12%, transparent);
}

.strength {
  margin-left: auto;
  font-size: 11px;
  font-weight: 600;
}

.strength.weak { color: var(--tide-danger); }
.strength.fair { color: var(--tide-warn); }
.strength.good { color: var(--tide-success); }
.strength.strong { color: var(--tide-primary); }

.code-row {
  display: flex;
  gap: var(--tide-space-2);
  width: 100%;
}

.code-row .el-input {
  flex: 1;
}

.code-row .el-button {
  flex: 0 0 auto;
  min-width: 118px;
}

.submit {
  width: 100%;
  margin-top: var(--tide-space-2);
}

/* 按钮式入口，理由见 LoginPage 中 .link-btn 的注释 */
.foot {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: var(--tide-space-2);
  margin-top: var(--tide-space-4);
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.link-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  padding: 6px 16px;
  border: 1px solid var(--tide-primary);
  border-radius: var(--tide-radius-sm);
  font-size: var(--tide-font-sm);
  font-weight: 600;
  line-height: 1.4;
  color: var(--tide-primary);
  background: transparent;
  transition: background-color 0.15s, color 0.15s;
}

.link-btn:hover {
  color: #fff;
  background: var(--tide-primary);
}

.link-btn:focus-visible {
  outline: 2px solid var(--tide-primary);
  outline-offset: 2px;
}
</style>
