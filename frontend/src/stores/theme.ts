import { defineStore } from 'pinia'
import { ref, watch } from 'vue'

/**
 * 主题 Store（4.5 节）。
 *
 * 换肤只改 documentElement 上的 CSS 变量，全站自动生效，且只触发使用该变量的属性重算。
 * 与「JS 遍历元素改内联样式」「加载多套样式表」相比，这是唯一既省性能又不随主题数膨胀的方案。
 */

export interface ThemeTokens {
  '--tide-primary': string
  '--tide-accent': string
  '--tide-bg': string
  '--tide-text': string
}

const PRESETS: Record<string, ThemeTokens> = {
  ocean: {
    '--tide-primary': '#3B7EA1',
    '--tide-accent': '#6BA8A9',
    '--tide-bg': '#F7FAFC',
    '--tide-text': '#1A202C'
  },
  dawn: {
    '--tide-primary': '#D98E73',
    '--tide-accent': '#E8B4A0',
    '--tide-bg': '#FDF9F5',
    '--tide-text': '#2D2A26'
  },
  forest: {
    '--tide-primary': '#4A7C59',
    '--tide-accent': '#89B39A',
    '--tide-bg': '#F5F9F5',
    '--tide-text': '#1F2A22'
  },
  midnight: {
    '--tide-primary': '#6B8CAE',
    '--tide-accent': '#8FA9C4',
    '--tide-bg': '#1A1F26',
    '--tide-text': '#E2E8F0'
  }
}

const STORAGE_KEY = 'tide.theme'

export const useThemeStore = defineStore('theme', () => {
  const preset = ref<string>('ocean')
  const dark = ref(false)
  const fontScale = ref(1)

  function applyToDom() {
    const root = document.documentElement
    const tokens = PRESETS[preset.value] ?? PRESETS.ocean
    Object.entries(tokens).forEach(([k, v]) => root.style.setProperty(k, v))
    root.style.setProperty('--tide-font-scale', String(fontScale.value))
    if (dark.value) {
      root.setAttribute('data-theme', 'dark')
      // 暗色下反转背景与文字，其余语义色保持
      root.style.setProperty('--tide-bg', '#12161C')
      root.style.setProperty('--tide-surface', '#1A1F26')
      root.style.setProperty('--tide-text', '#E2E8F0')
      root.style.setProperty('--tide-border', '#2D3748')
    } else {
      root.removeAttribute('data-theme')
      root.style.setProperty('--tide-surface', '#FFFFFF')
      root.style.setProperty('--tide-border', '#E2E8F0')
    }
  }

  function restore() {
    try {
      const raw = localStorage.getItem(STORAGE_KEY)
      if (raw) {
        const s = JSON.parse(raw)
        preset.value = s.preset ?? 'ocean'
        dark.value = !!s.dark
        fontScale.value = s.fontScale ?? 1
      }
    } catch {
      // 存储损坏时退回默认主题，不阻塞启动
    }
    applyToDom()
  }

  function setPreset(code: string) {
    preset.value = code
    applyToDom()
  }

  function toggleDark() {
    dark.value = !dark.value
    applyToDom()
  }

  function setFontScale(v: number) {
    fontScale.value = Math.min(1.5, Math.max(0.85, v))
    applyToDom()
  }

  watch([preset, dark, fontScale], () => {
    localStorage.setItem(
      STORAGE_KEY,
      JSON.stringify({ preset: preset.value, dark: dark.value, fontScale: fontScale.value })
    )
  })

  return { preset, dark, fontScale, presets: PRESETS, restore, setPreset, toggleDark, setFontScale }
})
