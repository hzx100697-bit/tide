<script setup lang="ts">
import { ref, computed } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Download, Delete, Lock, User } from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useQuotaStore } from '@/stores/quota'

/**
 * 我的（账号与数据）。
 *
 * 本页集中放三件与「信任」直接相关的事，且都不做隐藏：
 * 1 数据可见范围——谁能看到我的记录；
 * 2 数据导出——离开时可以带走；
 * 3 账号注销——真的能删干净。
 *
 * 这三件事写清楚，用户才会真的写真实内容。反之，如果用户不确定
 * 「会不会被看到」，他的记录就会变成表演，产品的价值随之归零。
 */

const router = useRouter()
const auth = useAuthStore()
const quota = useQuotaStore()

const exporting = ref(false)

const ageLabel = computed(() => {
  switch (auth.ageGroup) {
    case 'UNDER14': return '14 岁以下'
    case '14_17': return '14–17 岁'
    case 'ADULT': return '18 岁及以上'
    default: return '未填写'
  }
})

const quotaText = computed(() => {
  const s = quota.snapshot
  if (!s) return '—'
  return `${s.dailyRemaining} / ${s.dailyLimit}`
})

async function exportData() {
  exporting.value = true
  try {
    // 骨架阶段：导出走独立接口，正式实现返回 ZIP（JSON + CSV）
    ElMessage.info('数据导出接口将在下一阶段接入（返回 JSON + CSV 压缩包）')
  } finally {
    exporting.value = false
  }
}

async function clearRecords() {
  try {
    await ElMessageBox.confirm(
      '将删除全部心情记录与测评结果，且无法恢复。账号本身会保留。建议先导出数据。',
      '清空记录',
      { type: 'warning', confirmButtonText: '我确认清空', cancelButtonText: '取消' }
    )
  } catch {
    return
  }
  ElMessage.info('清空接口将在下一阶段接入')
}

async function deleteAccount() {
  try {
    await ElMessageBox.confirm(
      '账号注销后，所有记录、测评结果、安全计划会被永久删除，且无法恢复。',
      '注销账号',
      {
        type: 'error',
        confirmButtonText: '继续注销',
        cancelButtonText: '取消',
        confirmButtonClass: 'el-button--danger'
      }
    )
  } catch {
    return
  }
  // 二次确认：注销是不可逆操作，必须阻断误触
  try {
    await ElMessageBox.prompt('请输入「注销」两个字以确认', '最后确认', {
      confirmButtonText: '确认注销',
      cancelButtonText: '取消',
      inputPattern: /^注销$/,
      inputErrorMessage: '请输入「注销」'
    })
  } catch {
    return
  }
  ElMessage.info('注销接口将在下一阶段接入')
}

function go(name: string) {
  router.push({ name })
}
</script>

<template>
  <div class="profile">
    <header class="head">
      <h1>我的</h1>
    </header>

    <section class="card user-card">
      <div class="avatar">
        <el-icon><User /></el-icon>
      </div>
      <div class="user-info">
        <div class="name-row">
          <h2>{{ auth.nickname || '未设置昵称' }}</h2>
          <span v-if="auth.vip" class="vip">会员</span>
        </div>
        <p class="meta">
          年龄段：{{ ageLabel }}
          <span v-if="auth.isMinor" class="minor-note">· 未成年账号已启用内容分级</span>
        </p>
        <p class="meta">今日 AI 配额：{{ quotaText }}</p>
      </div>
    </section>

    <section class="card">
      <h2 class="section-title">数据与隐私</h2>

      <div class="row">
        <div class="row-main">
          <span class="row-title">
            <el-icon><Lock /></el-icon> 谁能看到我的记录
          </span>
          <span class="row-desc">
            只有你本人。管理员在后台只能看到「有多少条记录」这类统计数字，
            <strong>不能查看记录内容</strong>。家长监护功能仅在你自己开启后生效，
            且只共享测评分数区间，不共享文字内容。
          </span>
        </div>
      </div>

      <div class="row">
        <div class="row-main">
          <span class="row-title">记录是否用于训练模型</span>
          <span class="row-desc">
            不用于。发给 AI 的对话会经过厂商处理，但不会进入任何训练集；
            心情记录与备注完全不出服务端。
          </span>
        </div>
      </div>

      <div class="row">
        <div class="row-main">
          <span class="row-title">数据保存多久</span>
          <span class="row-desc">
            账号存续期间一直保存。注销账号后 30 天内彻底删除，
            期间可用同一账号登录撤销。
          </span>
        </div>
      </div>
    </section>

    <section class="card">
      <h2 class="section-title">我的数据</h2>

      <div class="row">
        <div class="row-main">
          <span class="row-title">导出全部数据</span>
          <span class="row-desc">包含心情记录、测评结果、练习记录、安全计划，格式为 JSON + CSV。</span>
        </div>
        <el-button :icon="Download" :loading="exporting" @click="exportData">导出</el-button>
      </div>

      <div class="row">
        <div class="row-main">
          <span class="row-title">清空记录</span>
          <span class="row-desc">删除全部心情记录与测评结果，账号保留。此操作不可恢复。</span>
        </div>
        <el-button :icon="Delete" @click="clearRecords">清空</el-button>
      </div>

      <div class="row danger-row">
        <div class="row-main">
          <span class="row-title danger">注销账号</span>
          <span class="row-desc">永久删除账号与全部数据，30 天后不可撤销。</span>
        </div>
        <el-button type="danger" plain @click="deleteAccount">注销</el-button>
      </div>
    </section>

    <section class="card">
      <h2 class="section-title">快捷入口</h2>
      <div class="links">
        <el-button text type="primary" @click="go('safety')">安全计划</el-button>
        <el-button text type="primary" @click="go('calendar')">日历回顾</el-button>
        <el-button text type="primary" @click="go('theme')">外观设置</el-button>
        <el-button text type="primary" @click="go('self-index')">自助索引</el-button>
      </div>
    </section>

    <section class="card boundary">
      <h2 class="section-title">这个产品的边界</h2>
      <p>
        潮汐是一个自助工具，不是医疗服务。它不能诊断、不能开药、不能替代咨询。
        它能做的是：帮你把感受说清楚、帮你记住一些方法、在你需要的时候提醒你可以找谁。
      </p>
      <p>
        如果它对你没有帮助，那不是你的问题——工具和人不一定匹配。
        去找一个真实的人聊聊，比自己硬撑更有效率。
      </p>
    </section>
  </div>
</template>

<style scoped>
.profile {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-3);
  max-width: 760px;
}

.head h1 {
  margin: 0;
  font-size: var(--tide-font-xl);
}

.card {
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.user-card {
  display: flex;
  align-items: center;
  gap: var(--tide-space-3);
}

.avatar {
  display: grid;
  place-items: center;
  width: 52px;
  height: 52px;
  border-radius: 50%;
  font-size: 22px;
  color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
}

.name-row {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
}

.name-row h2 {
  margin: 0;
  font-size: var(--tide-font-lg);
}

.vip {
  padding: 1px 7px;
  border-radius: 4px;
  font-size: 11px;
  font-weight: 700;
  color: #fff;
  background: var(--tide-warn);
}

.meta {
  margin: 2px 0 0;
  font-size: 12px;
  color: var(--tide-text-muted);
}

.minor-note {
  color: var(--tide-info);
}

.section-title {
  margin: 0 0 var(--tide-space-2);
  font-size: var(--tide-font-base);
  font-weight: 600;
}

.row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: var(--tide-space-3);
  padding: var(--tide-space-2) 0;
  border-top: 1px solid var(--tide-border);
}

.row:first-of-type {
  border-top: none;
  padding-top: 0;
}

.row-main {
  display: flex;
  flex-direction: column;
  gap: 3px;
  flex: 1;
}

.row-title {
  display: flex;
  align-items: center;
  gap: 5px;
  font-size: var(--tide-font-sm);
  font-weight: 600;
}

.row-title.danger {
  color: var(--tide-danger);
}

.row-desc {
  font-size: 12px;
  line-height: 1.8;
  color: var(--tide-text-muted);
}

.row-desc strong {
  color: var(--tide-text);
}

.danger-row {
  border-top-color: color-mix(in srgb, var(--tide-danger) 25%, var(--tide-border));
}

.links {
  display: flex;
  gap: var(--tide-space-2);
  flex-wrap: wrap;
}

.boundary {
  border-left: 3px solid var(--tide-accent);
}

.boundary p {
  margin: 0 0 var(--tide-space-2);
  font-size: var(--tide-font-sm);
  line-height: 1.9;
  color: var(--tide-text-muted);
}

.boundary p:last-child {
  margin-bottom: 0;
}
</style>
