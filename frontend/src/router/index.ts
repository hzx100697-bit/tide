import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router'
import { useAuthStore } from '@/stores/auth'

/**
 * 路由与守卫（4.3 节）。
 *
 * 守卫分三道：beforeEach 校验登录态并静默刷新；meta 校验角色与权益；afterEach 收尾。
 *
 * 【重要】守卫运行在浏览器，只是体验优化，<b>不是安全边界</b>——
 * 用户可以在控制台改 JS 绕过。真正的权限校验在后端拦截器与 Service 二次执行。
 * 前端防误操作，后端防越权，两者不可互相替代。
 */

const routes: RouteRecordRaw[] = [
  { path: '/', redirect: '/dashboard' },
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/auth/LoginPage.vue'),
    meta: { public: true }
  },
  {
    path: '/register',
    name: 'register',
    component: () => import('@/views/auth/RegisterPage.vue'),
    meta: { public: true }
  },
  {
    // 监护人不是本站用户，不会登录，因此必须 public
    path: '/guardian-consent',
    name: 'guardian-consent',
    component: () => import('@/views/account/GuardianConsentPage.vue'),
    meta: { public: true, title: '监护人确认' }
  },
  {
    // SOS 单列在布局之外：危机页面不该出现导航栏分散注意力，也少一层依赖
    path: '/sos',
    name: 'sos',
    component: () => import('@/views/safety/SOSPage.vue'),
    meta: { title: 'SOS' }
  },
  {
    path: '/',
    component: () => import('@/components/layout/AppLayout.vue'),
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/dashboard/DashboardPage.vue'),
        meta: { title: '今日' }
      },
      {
        path: 'record',
        name: 'record',
        component: () => import('@/views/record/RecordPage.vue'),
        meta: { title: '记录' }
      },
      {
        path: 'record/calendar',
        name: 'calendar',
        component: () => import('@/views/record/CalendarPage.vue'),
        meta: { title: '日历' }
      },
      {
        path: 'record/sleep',
        name: 'sleep',
        component: () => import('@/views/record/SleepPage.vue'),
        meta: { title: '睡眠' }
      },
      {
        path: 'diary',
        name: 'diary',
        component: () => import('@/views/diary/DiaryPage.vue'),
        meta: { title: '日记' }
      },
      {
        path: 'exercise',
        name: 'exercise',
        component: () => import('@/views/exercise/ExercisePage.vue'),
        meta: { title: 'CBT 练习' }
      },
      {
        path: 'exercise/thought-record',
        name: 'thought-record',
        component: () => import('@/views/exercise/ThoughtRecordPage.vue'),
        meta: { title: '七栏思维记录' }
      },
      {
        path: 'exercise/self-index',
        name: 'self-index',
        component: () => import('@/views/exercise/SelfIndexPage.vue'),
        meta: { title: '自助索引' }
      },
      {
        path: 'exercise/activities',
        name: 'activities',
        component: () => import('@/views/exercise/ActivityPage.vue'),
        meta: { title: '行为激活' }
      },
      {
        path: 'exercise/scenarios',
        name: 'scenarios',
        component: () => import('@/views/exercise/ScenarioPage.vue'),
        meta: { title: '情景练习' }
      },
      {
        path: 'assessment',
        name: 'assessment',
        component: () => import('@/views/assessment/AssessmentPage.vue'),
        meta: { title: '测评' }
      },
      {
        path: 'ai',
        name: 'ai',
        component: () => import('@/views/ai/ChatPage.vue'),
        meta: { title: 'AI 陪伴' }
      },
      {
        path: 'ai/insights',
        name: 'insights',
        component: () => import('@/views/ai/InsightPage.vue'),
        meta: { title: '洞察与报告' }
      },
      {
        path: 'ai/knowledge',
        name: 'knowledge-ask',
        component: () => import('@/views/ai/KnowledgeAskPage.vue'),
        meta: { title: '知识库问答' }
      },
      {
        path: 'safety',
        name: 'safety',
        component: () => import('@/views/safety/SafetyPage.vue'),
        meta: { title: '安全计划' }
      },
      {
        path: 'theme',
        name: 'theme',
        component: () => import('@/views/theme/ThemePage.vue'),
        meta: { title: '外观' }
      },
      {
        path: 'color-lab',
        name: 'color-lab',
        component: () => import('@/views/color/ColorLabPage.vue'),
        meta: { title: '色彩实验室' }
      },
      {
        path: 'profile',
        name: 'profile',
        component: () => import('@/views/profile/ProfilePage.vue'),
        meta: { title: '我的' }
      },
      {
        path: 'account/security',
        name: 'security',
        component: () => import('@/views/account/SecurityPage.vue'),
        meta: { title: '账号与安全' }
      },
      {
        path: 'account/consent',
        name: 'consent',
        component: () => import('@/views/account/ConsentPage.vue'),
        meta: { title: '知情同意' }
      },
      {
        path: 'member',
        name: 'member',
        component: () => import('@/views/member/MemberPage.vue'),
        meta: { title: '会员中心' }
      },
      {
        path: 'guardian',
        name: 'guardian',
        component: () => import('@/views/guardian/GuardianPage.vue'),
        meta: { title: '监护' }
      },
      {
        path: 'admin',
        name: 'admin',
        component: () => import('@/views/admin/AdminPage.vue'),
        // 前端只做「隐藏入口」，真正的权限校验在 AdminController.requireAdmin()
        meta: { title: '管理端', role: 'ADMIN' }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    name: 'not-found',
    component: () => import('@/views/error/NotFoundPage.vue'),
    meta: { public: true }
  }
]

const router = createRouter({
  history: createWebHistory(),
  routes,
  scrollBehavior: () => ({ top: 0 })
})

router.beforeEach((to) => {
  const auth = useAuthStore()
  if (to.meta.public) return true
  if (!auth.isLogin) {
    // 带上原路径，登录后跳回
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  // 角色门禁：只挡前端误入，后端每个管理接口都会再校验一次
  if (to.meta.role && to.meta.role !== auth.role) {
    return { name: 'dashboard' }
  }
  return true
})

router.afterEach((to) => {
  const title = to.meta.title as string | undefined
  document.title = title ? `${title} · 潮汐 Tide` : '潮汐 Tide'
})

export default router
