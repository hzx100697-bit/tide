<script setup lang="ts">
import { useRouter } from 'vue-router'
import { WarningFilled } from '@element-plus/icons-vue'

/**
 * 404 页。
 *
 * 不做「你迷路了」这类俏皮文案——本产品的用户可能正处于低落状态，
 * 一句玩笑会被读成嘲讽。只给事实与两个出口。
 */

const router = useRouter()

function goHome() {
  router.replace({ name: 'dashboard' })
}

function goBack() {
  if (window.history.length > 1) {
    router.back()
  } else {
    goHome()
  }
}
</script>

<template>
  <div class="not-found">
    <el-icon class="ico"><WarningFilled /></el-icon>
    <h1>这个页面不存在</h1>
    <p class="desc">
      地址可能输错了，或者这个页面已经下线。你的数据没有受到影响。
    </p>

    <div v-if="$route.query.from" class="from">
      来源：{{ $route.query.from }}
    </div>

    <div class="ops">
      <el-button type="primary" @click="goHome">回到今日</el-button>
      <el-button @click="goBack">返回上一页</el-button>
    </div>

    <p class="urgent">
      如果你此刻状态不好、需要人说话，
      <a href="tel:4001619995">400-161-9995</a> 是 24 小时心理援助热线。
    </p>
  </div>
</template>

<style scoped>
.not-found {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: var(--tide-space-3);
  min-height: 70vh;
  padding: var(--tide-space-4);
  text-align: center;
}

.ico {
  font-size: 40px;
  color: var(--tide-warn);
}

h1 {
  margin: 0;
  font-size: var(--tide-font-xl);
  font-weight: 600;
}

.desc {
  margin: 0;
  max-width: 420px;
  font-size: var(--tide-font-sm);
  line-height: 1.9;
  color: var(--tide-text-muted);
}

.from {
  padding: 4px 10px;
  border-radius: 4px;
  font-size: 12px;
  font-family: ui-monospace, monospace;
  color: var(--tide-text-muted);
  background: color-mix(in srgb, var(--tide-text-muted) 10%, transparent);
}

.ops {
  display: flex;
  gap: var(--tide-space-2);
}

.urgent {
  margin: var(--tide-space-4) 0 0;
  padding: var(--tide-space-3);
  max-width: 460px;
  border-radius: var(--tide-radius-sm);
  font-size: 12px;
  line-height: 1.9;
  color: var(--tide-text-muted);
  background: color-mix(in srgb, var(--tide-accent) 7%, transparent);
}

.urgent a {
  font-weight: 600;
  color: var(--tide-primary);
}
</style>
