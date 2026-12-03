import { defineStore } from 'pinia'
import { ref } from 'vue'
import { aiApi, type QuotaSnapshot } from '@/api'

/**
 * 配额 Store。顶部提示条与 AI 页同时读取，且每次调用后需递减——
 * 符合「被两个以上互不包含的页面同时需要」的判据（4.4 节）。
 */
export const useQuotaStore = defineStore('quota', () => {
  const snapshot = ref<QuotaSnapshot | null>(null)
  const loading = ref(false)

  async function refresh() {
    loading.value = true
    try {
      snapshot.value = await aiApi.quota()
    } finally {
      loading.value = false
    }
  }

  function apply(next: QuotaSnapshot) {
    snapshot.value = next
  }

  return { snapshot, loading, refresh, apply }
})
