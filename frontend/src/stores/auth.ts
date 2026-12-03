import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { authApi, type LoginVO } from '@/api'
import { setAccessToken } from '@/api/request'

/**
 * 认证 Store（4.4 节）。
 *
 * 判断数据是否进 Store 的标准只有一条：是否被两个以上互不包含的页面同时需要。
 * userId / role / vip 被导航栏、路由守卫、内容分级同时读取，所以进 Store。
 */
export const useAuthStore = defineStore('auth', () => {
  const userId = ref<number | null>(null)
  const nickname = ref('')
  const role = ref('USER')
  const ageGroup = ref('UNKNOWN')
  const vip = ref(false)
  const verifyRequired = ref(false)
  const loaded = ref(false)

  const isLogin = computed(() => userId.value !== null)
  const isAdmin = computed(() => role.value === 'ADMIN')
  const isMinor = computed(() => ageGroup.value === 'UNDER14' || ageGroup.value === '14_17')

  function apply(vo: LoginVO) {
    userId.value = vo.userId
    nickname.value = vo.nickname
    role.value = vo.role
    ageGroup.value = vo.ageGroup
    vip.value = vo.vip
    verifyRequired.value = vo.verifyRequired
    loaded.value = true
    setAccessToken(vo.accessToken)
  }

  async function login(account: string, password: string) {
    apply(await authApi.login(account, password))
  }

  async function register(payload: {
    username: string
    password: string
    phone: string
    code: string
    nickname?: string
  }) {
    apply(await authApi.register(payload))
  }

  async function logout() {
    try {
      await authApi.logout()
    } catch {
      // 令牌可能已失效，登出失败也应清本地状态
    }
    userId.value = null
    nickname.value = ''
    role.value = 'USER'
    ageGroup.value = 'UNKNOWN'
    vip.value = false
    loaded.value = false
    setAccessToken(null)
  }

  return { userId, nickname, role, ageGroup, vip, verifyRequired, loaded,
    isLogin, isAdmin, isMinor, login, register, logout, apply }
})
