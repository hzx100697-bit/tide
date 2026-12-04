<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { memberApi } from '@/api'
import { useAuthStore } from '@/stores/auth'

/**
 * FR-49 会员中心 + FR-65~68 购买链路 + FR-52 学生认证。
 *
 * 三条原则写进界面，不写在文档里就没人知道：
 * 1. 到期只降级不删数据（downgradeNote 原样展示）；
 * 2. 学生价是「认证后可享」，不是「自动打折」；
 * 3. 支付是演示通道，必须显式告知，不能让人以为真扣钱了。
 */

function v(row: any, key: string) {
  if (row == null) return undefined
  if (row[key] !== undefined) return row[key]
  return row[key.replace(/_([a-z])/g, (_, c) => c.toUpperCase())]
}

const auth = useAuthStore()
const loading = ref(false)
const paying = ref('')
const plans = ref<any>({ regular: [], student: [], studentVerified: false, note: '' })
const status = ref<any>({ vip: false })
const orders = ref<any[]>([])
const features = ref<any[]>([])
const student = ref<any>({ state: 'NONE' })

const stuDialog = ref(false)
const stuForm = ref<any>({ school: '', studentNo: '', enrollYear: new Date().getFullYear(), graduateYear: new Date().getFullYear() + 4 })

const currentList = computed<any[]>(() => {
  const list = plans.value.studentVerified ? plans.value.student : plans.value.regular
  return (list ?? []).filter(Boolean)
})

const STATE_TEXT: Record<string, string> = {
  PENDING: '待支付',
  PAID: '已支付',
  CLOSED: '已关闭',
  REFUNDED: '已退款'
}

function yuan(cent: any) {
  const n = Number(cent ?? 0)
  return (n / 100).toFixed(2)
}

function days(plan: any) {
  const d = Number(v(plan, 'duration_days') ?? 0)
  if (d % 365 === 0) return `${d / 365} 年`
  if (d % 30 === 0) return `${d / 30} 个月`
  return `${d} 天`
}

async function load() {
  loading.value = true
  try {
    const [p, s, o, f, st] = await Promise.all([
      memberApi.plans(), memberApi.status(), memberApi.orders(),
      memberApi.features(), memberApi.studentStatus()
    ])
    plans.value = p
    status.value = s
    orders.value = o ?? []
    features.value = f ?? []
    student.value = st ?? {}
  } catch (e: any) {
    ElMessage.error(e?.message || '加载失败')
  } finally {
    loading.value = false
  }
}

/**
 * 下单 → 支付两步分开，是为了对齐真实支付：
 * 真实环境里第二步会跳到收银台，这里换成确认框。
 */
async function buy(plan: any) {
  const code = v(plan, 'code')
  const name = v(plan, 'name')
  try {
    await ElMessageBox.confirm(
      `${name}　¥${yuan(v(plan, 'price_cent'))} ／ ${days(plan)}\n\n演示通道：点击「去支付」会立即标记为已支付，不发生真实扣款。`,
      '确认购买',
      { confirmButtonText: '去支付', cancelButtonText: '再想想' }
    )
  } catch {
    return
  }
  paying.value = code
  try {
    const order: any = await memberApi.createOrder(code)
    const orderNo = order?.orderNo
    if (!orderNo) throw new Error('下单失败')
    const r: any = await memberApi.pay(orderNo)
    ElMessage.success(r?.message || '开通成功')
    await load()
    // 顶栏的 VIP 角标读的是 store，支付后直接同步，避免要刷新页面才变
    auth.vip = !!status.value.vip
  } catch (e: any) {
    ElMessage.error(e?.message || '支付失败')
  } finally {
    paying.value = ''
  }
}

async function claimTrial() {
  try {
    await memberApi.trial()
    ElMessage.success('7 天体验已开通')
    await load()
    auth.vip = !!status.value.vip
  } catch (e: any) {
    ElMessage.error(e?.message || '领取失败')
  }
}

function openStudent() {
  stuDialog.value = true
}

async function submitStudent() {
  if (!stuForm.value.school.trim() || !stuForm.value.studentNo.trim()) {
    ElMessage.warning('院校与学号都要填')
    return
  }
  try {
    const r: any = await memberApi.verifyStudent({
      school: stuForm.value.school.trim(),
      studentNo: stuForm.value.studentNo.trim(),
      enrollYear: stuForm.value.enrollYear,
      graduateYear: stuForm.value.graduateYear
    })
    ElMessage.success(r?.note || '已提交')
    stuDialog.value = false
    await load()
  } catch (e: any) {
    ElMessage.error(e?.message || '提交失败')
  }
}

onMounted(load)
</script>

<template>
  <div class="page" v-loading="loading">
    <header class="head">
      <div>
        <h1>会员中心</h1>
        <p class="sub">基础记录功能永久免费，付费只买「更省事」的部分</p>
      </div>
      <el-tag v-if="status.vip" type="warning" effect="dark">
        {{ status.endAt ? '有效期至 ' + String(status.endAt).slice(0, 10) : '会员生效中' }}
      </el-tag>
      <el-tag v-else effect="plain">未开通</el-tag>
    </header>

    <!-- 到期降级说明：数据不会消失，这一点必须写出来 -->
    <el-alert
      v-if="status.downgraded && status.downgradeNote"
      :title="status.downgradeNote"
      type="info"
      :closable="false"
      show-icon
    />

    <section class="card">
      <div class="card-head">
        <h2>套餐</h2>
        <span v-if="plans.note" class="note">{{ plans.note }}</span>
      </div>

      <div class="plans">
        <div v-for="p in currentList" :key="v(p, 'code')" class="plan">
          <div class="plan-name">{{ v(p, 'name') }}</div>
          <div class="price"><i>¥</i>{{ yuan(v(p, 'price_cent')) }}</div>
          <div class="plan-days">{{ days(p) }}</div>
          <el-button
            type="primary"
            size="small"
            :loading="paying === v(p, 'code')"
            @click="buy(p)"
          >立即开通</el-button>
        </div>
      </div>

      <div class="row">
        <el-button v-if="!status.trialUsed" size="small" @click="claimTrial">领取 7 天体验（每账号一次）</el-button>
        <el-button v-else size="small" disabled>体验已领取</el-button>
        <el-button size="small" @click="openStudent">学生认证（享学生价）</el-button>
      </div>
    </section>

    <section class="card">
      <div class="card-head"><h2>权益对照</h2></div>
      <div class="features">
        <div v-for="f in features" :key="f.code" class="feature">
          <div class="feature-name">{{ f.name }}</div>
          <div class="feature-desc">{{ f.description }}</div>
          <div class="feature-limits">
            <span>免费 {{ f.free_limit ?? '—' }}</span>
            <span class="vip-limit">会员 {{ f.vip_limit ?? '不限' }}</span>
          </div>
        </div>
      </div>
    </section>

    <section class="card">
      <div class="card-head">
        <h2>学生认证</h2>
        <el-tag size="small" :type="student.active ? 'success' : 'info'" effect="plain">
          {{ student.active ? '已认证' : (student.state === 'PENDING' ? '审核中' : '未认证') }}
        </el-tag>
      </div>
      <p class="stu-note">
        有效期 12 个月；认证失效后按常规价续费，<b>已购会员按原到期日走完，不追补差价</b>。
        <span v-if="student.fallbackNote">{{ student.fallbackNote }}</span>
      </p>
      <el-button v-if="!student.active" size="small" @click="openStudent">提交认证</el-button>
    </section>

    <section class="card">
      <div class="card-head"><h2>订单记录</h2></div>
      <div v-if="!orders.length" class="empty">还没有订单。</div>
      <div v-else class="orders">
        <div v-for="o in orders" :key="v(o, 'order_no')" class="order">
          <div class="order-main">
            <span class="order-no">{{ v(o, 'order_no') }}</span>
            <span class="order-plan">{{ v(o, 'plan_code') }}</span>
          </div>
          <div class="order-side">
            <span class="amount">¥{{ yuan(v(o, 'amount_cent')) }}</span>
            <el-tag size="small" :type="v(o, 'state') === 'PAID' ? 'success' : 'info'" effect="plain">
              {{ STATE_TEXT[v(o, 'state')] || v(o, 'state') }}
            </el-tag>
            <span class="time">{{ String(v(o, 'created_at') ?? '').slice(0, 16) }}</span>
          </div>
        </div>
      </div>
    </section>

    <el-dialog v-model="stuDialog" title="学生认证" width="420px">
      <el-form label-width="82px">
        <el-form-item label="院校">
          <el-input v-model="stuForm.school" maxlength="64" placeholder="桂林电子科技大学" />
        </el-form-item>
        <el-form-item label="学号">
          <el-input v-model="stuForm.studentNo" maxlength="32" placeholder="同一院校学号唯一" />
        </el-form-item>
        <el-form-item label="入学年份">
          <el-input-number v-model="stuForm.enrollYear" :min="2000" :max="2100" />
        </el-form-item>
        <el-form-item label="预计毕业">
          <el-input-number v-model="stuForm.graduateYear" :min="2000" :max="2100" />
        </el-form-item>
      </el-form>
      <p class="form-note">
        演示环境不做学信网核验，提交后进入人工审核。
        超过「预计毕业年份 + 1 年」自动失效。
      </p>
      <template #footer>
        <el-button @click="stuDialog = false">取消</el-button>
        <el-button type="primary" @click="submitStudent">提交</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 14px; }
.head { display: flex; justify-content: space-between; align-items: center; gap: 12px; flex-wrap: wrap; }
h1 { font-size: 20px; margin: 0; color: var(--tide-text); }
.sub { margin: 4px 0 0; color: var(--tide-text-muted); font-size: var(--tide-font-sm); }

.card { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 14px; padding: 16px; }
.card-head { display: flex; align-items: baseline; gap: 10px; margin-bottom: 12px; }
.card-head h2 { font-size: 14px; margin: 0; color: var(--tide-text); }
.note { font-size: 11px; color: var(--tide-text-muted); }

.plans { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: 12px; }
.plan { border: 1px solid var(--tide-border); border-radius: 12px; padding: 14px; text-align: center;
  display: flex; flex-direction: column; gap: 6px; align-items: center; }
.plan-name { font-size: 13px; color: var(--tide-text); }
.price { font-size: 24px; font-weight: 700; color: var(--tide-primary); }
.price i { font-size: 13px; font-style: normal; margin-right: 2px; }
.plan-days { font-size: 11px; color: var(--tide-text-muted); }
.row { display: flex; gap: 8px; flex-wrap: wrap; margin-top: 14px; }

.features { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 10px; }
.feature { border: 1px solid var(--tide-border); border-radius: 10px; padding: 10px 12px; }
.feature-name { font-size: 13px; color: var(--tide-text); }
.feature-desc { font-size: 11px; color: var(--tide-text-muted); margin-top: 3px; line-height: 1.6; }
.feature-limits { display: flex; gap: 10px; margin-top: 6px; font-size: 11px; color: var(--tide-text-muted); }
.vip-limit { color: var(--tide-warn); }

.stu-note { font-size: 12px; line-height: 1.8; color: var(--tide-text-muted); margin: 0 0 12px; }
.form-note { font-size: 11px; line-height: 1.7; color: var(--tide-text-muted); margin: 0; }

.orders { display: flex; flex-direction: column; gap: 8px; }
.order { display: flex; justify-content: space-between; align-items: center; gap: 10px;
  padding: 9px 12px; border: 1px solid var(--tide-border); border-radius: 10px; }
.order-main { display: flex; gap: 10px; font-size: 12px; color: var(--tide-text); }
.order-no { font-family: ui-monospace, monospace; font-size: 11px; color: var(--tide-text-muted); }
.order-side { display: flex; align-items: center; gap: 10px; font-size: 12px; }
.amount { color: var(--tide-primary); font-weight: 600; }
.time { font-size: 11px; color: var(--tide-text-muted); }
.empty { font-size: 13px; color: var(--tide-text-muted); }
</style>
