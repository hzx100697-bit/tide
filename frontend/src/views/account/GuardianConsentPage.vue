<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRoute } from 'vue-router'

/**
 * 监护人确认页（FR-07），公开路由。
 *
 * 监护人不是本系统的用户，不会登录，所以这一页必须：
 * - 无需任何令牌即可打开（后端也把它列进了白名单）；
 * - 说清楚「同意的是什么」，而不是让他盲点一个按钮；
 * - 只允许确认一次，二次打开会明确告知已失效。
 */

const route = useRoute()
const token = String(route.query.token ?? '')
const state = ref<'loading' | 'ready' | 'done' | 'error'>('loading')
const message = ref('')

const KEY_POINTS = [
  ['孩子使用的是一款情绪记录工具', '它会记录心情、日记、思维记录与量表结果。'],
  ['这些内容不会展示给您', '您作为监护人能看到的是状态与趋势（分数、颜色、时长），看不到任何正文。'],
  ['出现风险时会提示您', '系统检测到自伤风险时，会向孩子展示求助资源，并通知您「有一次风险提示」，但不展示具体内容。'],
  ['您可以随时解除绑定', '解除后不再看到任何状态信息。']
]

async function confirm() {
  state.value = 'loading'
  try {
    const res = await fetch('/api/v1/consents/guardian/confirm', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ token })
    })
    const body = await res.json().catch(() => ({}))
    if (res.ok && body.code === 'OK') {
      state.value = 'done'
      message.value = '已完成确认，可以关闭本页。'
    } else if (res.status === 409) {
      state.value = 'done'
      message.value = '这条链接已经确认过了，无需重复操作。'
    } else {
      state.value = 'error'
      message.value = body.message || '链接已失效，请让孩子重新生成。'
    }
  } catch {
    state.value = 'error'
    message.value = '网络异常，请稍后重试。'
  }
}

onMounted(() => {
  if (!token) {
    state.value = 'error'
    message.value = '链接缺少令牌，请使用完整的链接打开。'
    return
  }
  state.value = 'ready'
})
</script>

<template>
  <div class="wrap">
    <div class="card">
      <div class="brand"><span class="dot" />潮汐 Tide</div>

      <template v-if="state === 'ready'">
        <h1>监护人知情同意</h1>
        <p class="lead">
          您的孩子正在使用「潮汐 Tide」，未满 18 周岁的用户需要监护人单独同意后才能继续使用。
          请先看一下下面四点，再决定是否同意。
        </p>
        <ul class="points">
          <li v-for="p in KEY_POINTS" :key="p[0]">
            <b>{{ p[0] }}</b>
            <span>{{ p[1] }}</span>
          </li>
        </ul>
        <button class="primary" @click="confirm">我已阅读，同意</button>
        <p class="foot">不同意也无需操作，直接关闭本页即可；孩子的账号将无法继续记录。</p>
      </template>

      <template v-else-if="state === 'loading'">
        <p class="lead">正在提交…</p>
      </template>

      <template v-else-if="state === 'done'">
        <div class="icon ok">✓</div>
        <h1>已完成</h1>
        <p class="lead">{{ message }}</p>
      </template>

      <template v-else>
        <div class="icon err">!</div>
        <h1>无法确认</h1>
        <p class="lead">{{ message }}</p>
      </template>
    </div>
  </div>
</template>

<style scoped>
.wrap { min-height: 100vh; display: grid; place-items: center; padding: 24px;
  background: var(--tide-bg); }
.card { width: 100%; max-width: 480px; background: var(--tide-surface);
  border: 1px solid var(--tide-border); border-radius: 16px; padding: 28px; }
.brand { display: flex; align-items: center; gap: 8px; font-weight: 600;
  color: var(--tide-primary); margin-bottom: 18px; }
.dot { width: 10px; height: 10px; border-radius: 50%; background: var(--tide-accent); }
h1 { font-size: 19px; margin: 0 0 10px; color: var(--tide-text); }
.lead { font-size: 13px; line-height: 1.9; color: var(--tide-text-muted); margin: 0 0 16px; }

.points { margin: 0 0 20px; padding: 0; list-style: none; display: flex; flex-direction: column; gap: 12px; }
.points li { font-size: 13px; line-height: 1.75; }
.points b { display: block; color: var(--tide-text); margin-bottom: 2px; }
.points span { color: var(--tide-text-muted); }

.primary { width: 100%; padding: 12px; border: none; border-radius: 10px; cursor: pointer;
  background: var(--tide-primary); color: #fff; font-size: 14px; font-weight: 600; }
.primary:hover { filter: brightness(1.06); }
.foot { font-size: 11px; line-height: 1.7; color: var(--tide-text-muted);
  margin: 12px 0 0; text-align: center; }

.icon { width: 44px; height: 44px; border-radius: 50%; display: grid; place-items: center;
  font-size: 22px; margin-bottom: 12px; }
.icon.ok { background: color-mix(in srgb, var(--tide-success, #4a9d7f) 18%, transparent);
  color: var(--tide-success, #4a9d7f); }
.icon.err { background: color-mix(in srgb, var(--tide-warn) 20%, transparent); color: var(--tide-warn); }
</style>
