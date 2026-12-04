<script setup lang="ts">
import { RouterView, RouterLink, useRoute, useRouter } from 'vue-router'
import { computed } from 'vue'
import {
  House, EditPen, Notebook, DataLine, ChatDotRound,
  Umbrella, User, Sunny, Moon, Reading, MoreFilled
} from '@element-plus/icons-vue'
import { useAuthStore } from '@/stores/auth'
import { useThemeStore } from '@/stores/theme'

/**
 * 顶部导航分两栏：主栏放每天都会点的 8 个入口，其余收进「更多」。
 *
 * 为什么不再全铺在顶上：69 项功能对应 18 个页面，全部平铺会挤成一行小字，
 * 反而找不到常用的那几个。低频入口（日历、睡眠、会员、监护、管理端）进折叠菜单，
 * 手机端也不会因为导航换行把内容压下去。
 */
const route = useRoute()
const router = useRouter()
const auth = useAuthStore()
const theme = useThemeStore()

const navs = [
  { name: 'dashboard', label: '今日', icon: House },
  { name: 'record', label: '记录', icon: EditPen },
  { name: 'diary', label: '日记', icon: Reading },
  { name: 'exercise', label: '练习', icon: Notebook },
  { name: 'assessment', label: '测评', icon: DataLine },
  { name: 'ai', label: 'AI', icon: ChatDotRound },
  { name: 'safety', label: '安全', icon: Umbrella },
  { name: 'profile', label: '我的', icon: User }
]

const moreGroups = computed(() => {
  const groups = [
    {
      title: '记录',
      items: [
        { name: 'calendar', label: '日历与纪念日' },
        { name: 'sleep', label: '睡眠日志' }
      ]
    },
    {
      title: '练习',
      items: [
        { name: 'self-index', label: '自助索引' },
        { name: 'thought-record', label: '七栏思维记录' },
        { name: 'activities', label: '行为激活' },
        { name: 'scenarios', label: '情景练习' }
      ]
    },
    {
      title: '洞察',
      items: [
        { name: 'insights', label: '建议与报告' },
        { name: 'knowledge-ask', label: '知识库问答' }
      ]
    },
    {
      title: '账号',
      items: [
        { name: 'security', label: '账号与安全' },
        { name: 'consent', label: '知情同意' },
        { name: 'member', label: '会员中心' },
        { name: 'guardian', label: '监护' }
      ]
    }
  ]
  if (auth.isAdmin) {
    groups.push({ title: '运维', items: [{ name: 'admin', label: '管理端' }] })
  }
  return groups
})

/** 子路由（如 record/calendar）也要点亮父级 tab，否则顶栏看起来「什么都没选中」 */
const active = computed(() => {
  const n = route.name as string
  const parentOf: Record<string, string> = {
    calendar: 'record', sleep: 'record',
    'self-index': 'exercise', 'thought-record': 'exercise',
    activities: 'exercise', scenarios: 'exercise',
    insights: 'ai', 'knowledge-ask': 'ai'
  }
  return parentOf[n] ?? n
})

const inMore = computed(() => moreGroups.value.some((g) => g.items.some((i) => i.name === route.name)))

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

        <el-dropdown trigger="click" placement="bottom-end">
          <span class="nav-item more" :class="{ active: inMore }">
            <el-icon><MoreFilled /></el-icon>
            <span>更多</span>
          </span>
          <template #dropdown>
            <div class="more-panel">
              <div v-for="g in moreGroups" :key="g.title" class="more-group">
                <div class="more-title">{{ g.title }}</div>
                <RouterLink
                  v-for="i in g.items"
                  :key="i.name"
                  :to="{ name: i.name }"
                  class="more-item"
                  :class="{ active: route.name === i.name }"
                >{{ i.label }}</RouterLink>
              </div>
            </div>
          </template>
        </el-dropdown>
      </nav>
      <div class="right">
        <RouterLink :to="{ name: 'sos' }" class="sos" title="现在很难受">SOS</RouterLink>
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

.nav-item.more { cursor: pointer; }

.more-panel { display: flex; gap: 18px; padding: 12px 16px; }
.more-group { display: flex; flex-direction: column; gap: 2px; min-width: 118px; }
.more-title { font-size: 10px; color: var(--tide-text-muted); margin-bottom: 4px; letter-spacing: .04em; }
.more-item {
  font-size: 12px; color: var(--tide-text); padding: 5px 8px; border-radius: 6px;
  white-space: nowrap;
}
.more-item:hover { background: color-mix(in srgb, var(--tide-primary) 8%, transparent); color: var(--tide-primary); }
.more-item.active { color: var(--tide-primary); font-weight: 600; }

.sos {
  font-size: 11px; font-weight: 700; letter-spacing: .04em;
  padding: 3px 9px; border-radius: 999px; color: #fff;
  background: #C97B7B;
}
.sos:hover { filter: brightness(1.08); }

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
