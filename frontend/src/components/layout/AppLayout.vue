<script setup lang="ts">
import { RouterView, RouterLink, useRoute, useRouter } from 'vue-router'
import { computed } from 'vue'
import {
  House, EditPen, Notebook, DataLine, ChatDotRound,
  Umbrella, Brush, User, Sunny, Moon
} from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useThemeStore } from '@/stores/theme'

const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const theme = useThemeStore()

const navs = [
  { name: 'dashboard', label: '今日', icon: House },
  { name: 'record', label: '记录', icon: EditPen },
  { name: 'exercise', label: '练习', icon: Notebook },
  { name: 'assessment', label: '测评', icon: DataLine },
  { name: 'ai', label: 'AI', icon: ChatDotRound },
  { name: 'safety', label: '安全', icon: Umbrella },
  { name: 'theme', label: '外观', icon: Brush },
  { name: 'profile', label: '我的', icon: User }
]

const active = computed(() => route.name as string)

async function doLogout() {
  await auth.logout()
  router.replace({ name: 'login' })
}
</script>

<template>
  <div class="layout">
    <header class="topbar">
      <div class="brand">
        <span class="dot" />
        <span class="name">潮汐 Tide</span>
      </div>
      <nav class="navs">
        <RouterLink
          v-for="n in navs"
          :key="n.name"
          :to="{ name: n.name }"
          class="nav-item"
          :class="{ active: active === n.name }"
        >
          <el-icon><component :is="n.icon" /></el-icon>
          <span>{{ n.label }}</span>
        </RouterLink>
      </nav>
      <div class="right">
        <button class="icon-btn" :title="theme.dark ? '切换亮色' : '切换暗色'" @click="theme.toggleDark()">
          <el-icon><component :is="theme.dark ? Sunny : Moon" /></el-icon>
        </button>
        <span v-if="auth.vip" class="vip-tag">VIP</span>
        <span class="who">{{ auth.nickname }}</span>
        <el-button text size="small" @click="doLogout">退出</el-button>
      </div>
    </header>

    <main class="main">
      <RouterView v-slot="{ Component }">
        <transition name="fade" mode="out-in">
          <component :is="Component" />
        </transition>
      </RouterView>
    </main>
  </div>
</template>

<style scoped>
.layout {
  min-height: 100%;
  display: flex;
  flex-direction: column;
  background: var(--tide-bg);
}

.topbar {
  position: sticky;
  top: 0;
  z-index: 10;
  display: flex;
  align-items: center;
  gap: var(--tide-space-4);
  padding: 0 var(--tide-space-4);
  height: 56px;
  background: var(--tide-surface);
  border-bottom: 1px solid var(--tide-border);
  backdrop-filter: blur(8px);
}

.brand {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
  font-weight: 600;
  color: var(--tide-primary);
  white-space: nowrap;
}

.dot {
  width: 10px;
  height: 10px;
  border-radius: 50%;
  background: var(--tide-accent);
}

.navs {
  display: flex;
  gap: 2px;
  flex: 1;
  overflow-x: auto;
}

.nav-item {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 6px 12px;
  border-radius: var(--tide-radius-sm);
  color: var(--tide-text-muted);
  font-size: var(--tide-font-sm);
  white-space: nowrap;
  transition: background 0.2s, color 0.2s;
}

.nav-item:hover {
  background: color-mix(in srgb, var(--tide-primary) 8%, transparent);
  color: var(--tide-primary);
}

.nav-item.active {
  background: color-mix(in srgb, var(--tide-primary) 14%, transparent);
  color: var(--tide-primary);
  font-weight: 600;
}

.right {
  display: flex;
  align-items: center;
  gap: var(--tide-space-2);
}

.icon-btn {
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-sm);
  background: transparent;
  color: var(--tide-text-muted);
  cursor: pointer;
}

.icon-btn:hover {
  color: var(--tide-primary);
  border-color: var(--tide-primary);
}

.vip-tag {
  padding: 1px 6px;
  border-radius: 4px;
  font-size: 11px;
  font-weight: 700;
  color: #fff;
  background: var(--tide-warn);
}

.who {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
  max-width: 100px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.main {
  flex: 1;
  width: 100%;
  max-width: 1080px;
  margin: 0 auto;
  padding: var(--tide-space-4);
}

.fade-enter-active,
.fade-leave-active {
  transition: opacity 0.18s ease;
}

.fade-enter-from,
.fade-leave-to {
  opacity: 0;
}

@media (max-width: 720px) {
  .topbar {
    gap: var(--tide-space-2);
    padding: 0 var(--tide-space-2);
  }
  .nav-item span {
    display: none;
  }
  .who {
    display: none;
  }
}
</style>
