import { createApp } from 'vue'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import 'element-plus/dist/index.css'

import App from './App.vue'
import router from './router'
import { useThemeStore } from './stores/theme'
import { useAuthStore } from './stores/auth'
import { setUnauthorizedHandler } from './api/request'
import './theme/tokens.css'

/**
 * 【启动期】顺序不可颠倒：createApp → use(pinia) → use(router) → mount。
 *
 * 若在 mount 之后才注册路由，首次渲染时 $route 为 undefined，
 * 守卫不执行，会出现「直接进入受保护页面而不跳登录」的缺陷（4.6 节）。
 */
const app = createApp(App)
const pinia = createPinia()

app.use(pinia)
app.use(router)
app.use(ElementPlus, { locale: zhCn })

// 主题必须在首次渲染前恢复，否则会闪一下默认配色
useThemeStore().restore()

// 令牌彻底失效时清空本地身份并回登录页
setUnauthorizedHandler(() => {
  useAuthStore().logout()
  // 已经在登录页就不跳了。否则每次 401 都会触发一次导航，
  // 导航守卫再跑一遍，日志里刷满重复的 NavigationDuplicated。
  if (router.currentRoute.value.name !== 'login') {
    router.replace({ name: 'login' })
  }
})

app.config.errorHandler = (err, _instance, info) => {
  // 兜底：组件抛异常时不再白屏，至少留下可诊断的日志
  console.error('[tide] 未捕获异常', err, info)
}

app.mount('#app')
