<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue'
import { aiApi } from '@/api'

/**
 * FR-38 危机应对 / SOS。
 *
 * 【核心约束】断网必须可用。
 * 因此：
 * - 号码与话术全部内置在本页，不依赖任何接口；
 * - 只能尝试从 /ai/crisis/resources 拉一次最新号码，失败就静默用内置的；
 * - 呼吸引导是纯前端定时器，不走网络；
 * - 用户填的「此刻能联系的人」写 localStorage，刷新与离线都还在。
 *
 * 这不是「锦上添花」的页面：真正需要的时刻，网络、电量、注意力都不可靠，
 * 所以按钮要大、步骤要少、不要登录态也不要动画延迟。
 */

const PHONE_FALLBACK = [
  { name: '全国 24 小时心理援助热线', phone: '12356', note: '国家卫健委统一热线' },
  { name: '北京心理危机研究与干预中心', phone: '010-82951332', note: '24 小时' },
  { name: '希望 24 热线', phone: '400-161-9995', note: '24 小时' },
  { name: '紧急医疗', phone: '120', note: '有生命危险时优先拨这个' }
]

const hotlines = ref<any[]>(PHONE_FALLBACK)
const online = ref(navigator.onLine)
const contacts = ref<{ name: string; phone: string }[]>([])

const breathing = ref(false)
const phase = ref<'吸' | '屏' | '呼' | '停'>('吸')
const secondsLeft = ref(4)
const cycles = ref(0)
let timer: any = null

/** 4-7-8：吸气 4 秒、屏息 7 秒、呼气 8 秒。呼气最长，是为了让副交感占上风 */
const PHASES: { key: typeof phase.value; sec: number }[] = [
  { key: '吸', sec: 4 },
  { key: '屏', sec: 7 },
  { key: '呼', sec: 8 }
]
let phaseIndex = 0

const phaseHint = computed(() => {
  if (phase.value === '吸') return '用鼻子慢慢吸气'
  if (phase.value === '屏') return '轻轻屏住'
  return '用嘴缓缓呼出'
})

const circleScale = computed(() => (phase.value === '吸' ? 1.35 : phase.value === '呼' ? 0.75 : 1))

function tick() {
  secondsLeft.value -= 1
  if (secondsLeft.value > 0) return
  phaseIndex = (phaseIndex + 1) % PHASES.length
  const next = PHASES[phaseIndex]
  phase.value = next.key
  secondsLeft.value = next.sec
  if (phaseIndex === 0) cycles.value += 1
}

function toggleBreathing() {
  if (breathing.value) {
    stopBreathing()
    return
  }
  breathing.value = true
  phaseIndex = 0
  phase.value = PHASES[0].key
  secondsLeft.value = PHASES[0].sec
  timer = setInterval(tick, 1000)
}

function stopBreathing() {
  breathing.value = false
  if (timer) clearInterval(timer)
  timer = null
}

function addContact() {
  contacts.value.push({ name: '', phone: '' })
}

function saveContacts() {
  const clean = contacts.value.filter((c) => c.name.trim() || c.phone.trim())
  contacts.value = clean
  localStorage.setItem('tide_sos_contacts', JSON.stringify(clean))
  flashTip()
}

function flashTip() {
  // 不引入 ElMessage：危机场景下任何依赖 CDN/异步加载的 UI 都可能不可用
  const tip = document.getElementById('sos-tip')
  if (tip) {
    tip.textContent = '已保存到本机，离线也能看到'
    setTimeout(() => (tip.textContent = ''), 2500)
  }
}

function loadContacts() {
  try {
    const raw = localStorage.getItem('tide_sos_contacts')
    if (raw) contacts.value = JSON.parse(raw)
  } catch {
    contacts.value = []
  }
}

/** 尝试拉最新热线；失败就保留内置号码，不弹任何错误 */
async function refreshHotlines() {
  try {
    const r: any = await aiApi.crisisResources()
    const list = r?.hotlines ?? r?.resources ?? []
    if (Array.isArray(list) && list.length) {
      hotlines.value = list.map((x: any) => ({
        name: x.name, phone: x.phone ?? x.number, note: x.note ?? x.hours ?? ''
      }))
      localStorage.setItem('tide_sos_hotlines', JSON.stringify(hotlines.value))
    }
  } catch {
    const cached = localStorage.getItem('tide_sos_hotlines')
    if (cached) {
      try { hotlines.value = JSON.parse(cached) } catch { /* 用内置的 */ }
    }
  }
}

function onOnline() { online.value = true }
function onOffline() { online.value = false }

onMounted(() => {
  loadContacts()
  const cached = localStorage.getItem('tide_sos_hotlines')
  if (cached) {
    try { hotlines.value = JSON.parse(cached) } catch { /* ignore */ }
  }
  if (navigator.onLine) refreshHotlines()
  window.addEventListener('online', onOnline)
  window.addEventListener('offline', onOffline)
})

onUnmounted(() => {
  stopBreathing()
  window.removeEventListener('online', onOnline)
  window.removeEventListener('offline', onOffline)
})
</script>

<template>
  <div class="page">
    <header class="head">
      <div>
        <h1>SOS · 现在很难受</h1>
        <p class="sub">这个页面不依赖网络，断网也能用</p>
      </div>
      <span class="net" :class="{ off: !online }">{{ online ? '在线' : '离线（本页仍可用）' }}</span>
    </header>

    <!-- 第一步：先呼吸，把强度降下来 -->
    <section class="card breathe-card">
      <h2>先跟着做 3 轮呼吸</h2>
      <div class="breath-stage">
        <div class="circle" :style="{ transform: `scale(${breathing ? circleScale : 1})` }">
          <span class="phase">{{ breathing ? phase : '开始' }}</span>
          <span v-if="breathing" class="count">{{ secondsLeft }}</span>
        </div>
      </div>
      <p class="hint">{{ breathing ? phaseHint : '4 秒吸气 · 7 秒屏息 · 8 秒呼气' }}</p>
      <div class="breathe-actions">
        <el-button type="primary" size="large" @click="toggleBreathing">
          {{ breathing ? '停止' : '开始' }}
        </el-button>
        <span v-if="cycles" class="cycles">已完成 {{ cycles }} 轮</span>
      </div>
    </section>

    <!-- 第二步：找人 -->
    <section class="card">
      <h2>打电话</h2>
      <p class="hint">有生命危险请直接拨 120，不必先看完这一页。</p>
      <div class="hotlines">
        <a v-for="h in hotlines" :key="h.phone" class="hotline" :href="'tel:' + h.phone">
          <div>
            <b>{{ h.name }}</b>
            <span>{{ h.note }}</span>
          </div>
          <span class="number">{{ h.phone }}</span>
        </a>
      </div>
    </section>

    <!-- 第三步：提前写下能联系的人 -->
    <section class="card">
      <h2>此刻能联系的人</h2>
      <p class="hint">
        现在写下来，等需要时就不用想。只存在这台设备上，不上传服务器。
      </p>
      <div v-if="contacts.length" class="contacts">
        <div v-for="(c, i) in contacts" :key="i" class="contact">
          <el-input v-model="c.name" placeholder="称呼" style="max-width: 120px" />
          <el-input v-model="c.phone" placeholder="电话" style="max-width: 160px" />
          <a v-if="c.phone" class="call" :href="'tel:' + c.phone">拨打</a>
        </div>
      </div>
      <div class="row">
        <el-button size="small" @click="addContact">添加一位</el-button>
        <el-button size="small" type="primary" @click="saveContacts">保存到本机</el-button>
        <span id="sos-tip" class="tip"></span>
      </div>
    </section>

    <section class="card calm">
      <h2>如果什么都做不了</h2>
      <p>
        就坐着，把脚踩在地上，感觉一下地面。这种状态不会一直持续，
        它会过去，你不需要在这一分钟里解决任何事。
      </p>
      <p class="small">
        本页不替代专业救助。若你已计划伤害自己，请立即拨打 120 或让身边的人陪着你去急诊。
      </p>
    </section>
  </div>
</template>

<style scoped>
.page { display: flex; flex-direction: column; gap: 14px; max-width: 560px; margin: 0 auto; }
.head { display: flex; justify-content: space-between; align-items: center; gap: 12px; }
h1 { font-size: 20px; margin: 0; color: var(--tide-text); }
.sub { margin: 4px 0 0; color: var(--tide-text-muted); font-size: var(--tide-font-sm); }
.net { font-size: 11px; padding: 2px 8px; border-radius: 999px;
  background: color-mix(in srgb, var(--tide-success, #4a9d7f) 16%, transparent); color: var(--tide-text); }
.net.off { background: color-mix(in srgb, var(--tide-warn) 20%, transparent); }

.card { background: var(--tide-surface); border: 1px solid var(--tide-border);
  border-radius: 14px; padding: 18px; }
.card h2 { font-size: 15px; margin: 0 0 10px; color: var(--tide-text); }
.hint { font-size: 12px; line-height: 1.75; color: var(--tide-text-muted); margin: 0; }

.breathe-card { text-align: center; }
.breath-stage { display: grid; place-items: center; height: 180px; margin: 10px 0; }
.circle {
  width: 120px; height: 120px; border-radius: 50%;
  display: grid; place-items: center;
  background: color-mix(in srgb, var(--tide-primary) 18%, transparent);
  border: 2px solid color-mix(in srgb, var(--tide-primary) 45%, transparent);
  transition: transform 1s ease-in-out;
}
.phase { font-size: 20px; color: var(--tide-primary); }
.count { display: block; font-size: 12px; color: var(--tide-text-muted); }
.breathe-actions { display: flex; flex-direction: column; align-items: center; gap: 8px; }
.cycles { font-size: 12px; color: var(--tide-text-muted); }

.hotlines { display: flex; flex-direction: column; gap: 8px; }
.hotline { display: flex; justify-content: space-between; align-items: center;
  padding: 12px 14px; border: 1px solid var(--tide-border); border-radius: 12px;
  text-decoration: none; color: inherit; }
.hotline:hover { border-color: var(--tide-primary); }
.hotline b { display: block; font-size: 13px; color: var(--tide-text); }
.hotline span { font-size: 11px; color: var(--tide-text-muted); }
.number { font-size: 16px; font-weight: 700; color: var(--tide-primary); font-family: ui-monospace, monospace; }

.contacts { display: flex; flex-direction: column; gap: 8px; margin-bottom: 10px; }
.contact { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.call { font-size: 12px; color: var(--tide-primary); text-decoration: none; }
.row { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.tip { font-size: 11px; color: var(--tide-success, #4a9d7f); }

.calm { border-left: 3px solid var(--tide-accent); }
.calm p { font-size: 13px; line-height: 2; color: var(--tide-text); margin: 0 0 10px; }
.calm .small { font-size: 11px; color: var(--tide-text-muted); margin: 0; }
</style>
