<script setup lang="ts">
/**
 * 色彩实验室（开发用预览页）。
 *
 * 这个页面不是给用户看的，是给「验收 FR-10 到底做成什么样」用的：
 * 能在一屏里同时看到色盘、混合结果、潮汐图形和色名库全貌。
 * 答辩演示时也可以直接开这一页。
 */
import { computed, ref } from 'vue'
import ColorPicker from '@/components/color/ColorPicker.vue'
import TideSea from '@/components/color/TideSea.vue'
import { deriveLayers } from '@/components/color/sea'

/** 前端本地实现一份混合，用于「还没保存时」的实时预览。
 *  注意：最终落库的色名以服务端为准——服务端有色名库和 Lab 实现，
 *  前端这份只为了不让用户在拖滑块时看到空白。两处算法必须一致。 */
const picked = ref<{ hex: string; weight: number }[]>([
  { hex: '#e8a87c', weight: 1 },
  { hex: '#4a5d6e', weight: 1 }
])

const intensity = ref(60)

function hexToRgb(hex: string): [number, number, number] {
  const n = parseInt(hex.replace('#', ''), 16)
  return [(n >> 16) & 255, (n >> 8) & 255, n & 255]
}

function srgbToLinear(c: number) {
  const v = c / 255
  return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4)
}

function linearToSrgb(c: number) {
  return c <= 0.0031308 ? c * 12.92 : 1.055 * Math.pow(c, 1 / 2.4) - 0.055
}

/**
 * 前端 Lab 混合（与后端 ColorSpace.mix 等价）。
 *
 * 这里必须自己实现一遍，不能「等接口返回」：
 * 用户拖权重滑块时要实时看到颜色变化，等一次网络往返会明显卡顿。
 * 代价是两处代码要同步维护，所以两边都有注释互相指路。
 */
const mixedHex = computed(() => {
  if (picked.value.length === 0) return '#cccccc'
  const total = picked.value.reduce((s, p) => s + Math.max(p.weight, 0), 0) || 1

  let L = 0
  let A = 0
  let B = 0
  for (const p of picked.value) {
    const [r, g, b] = hexToRgb(p.hex)
    const rl = srgbToLinear(r)
    const gl = srgbToLinear(g)
    const bl = srgbToLinear(b)
    const x = rl * 0.4124564 + gl * 0.3575761 + bl * 0.1804375
    const y = rl * 0.2126729 + gl * 0.7151522 + bl * 0.072175
    const z = rl * 0.0193339 + gl * 0.119192 + bl * 0.9503041

    const fy = labF(y / 1.0)
    const lab = {
      l: 116 * fy - 16,
      a: 500 * (labF(x / 0.95047) - fy),
      b: 200 * (fy - labF(z / 1.08883))
    }
    const w = Math.max(p.weight, 0) / total
    L += lab.l * w
    A += lab.a * w
    B += lab.b * w
  }

  const fy = (L + 16) / 116
  const fx = fy + A / 500
  const fz = fy - B / 200
  const X = 0.95047 * labFInv(fx)
  const Y = 1.0 * labFInv(fy)
  const Z = 1.08883 * labFInv(fz)

  const rl = X * 3.2404542 + Y * -1.5371385 + Z * -0.4985314
  const gl = X * -0.969266 + Y * 1.8760108 + Z * 0.041556
  const bl = X * 0.0556434 + Y * -0.2040259 + Z * 1.0572252

  const to8 = (v: number) =>
    Math.max(0, Math.min(255, Math.round(linearToSrgb(v) * 255)))
  const h = (n: number) => n.toString(16).padStart(2, '0')
  return `#${h(to8(rl))}${h(to8(gl))}${h(to8(bl))}`
})

function labF(t: number) {
  const E = 216 / 24389
  return t > E ? Math.cbrt(t) : (24389 / 27 * t + 16) / 116
}
function labFInv(t: number) {
  const E = 216 / 24389
  const t3 = t * t * t
  return t3 > E ? t3 : (116 * t - 16) / (24389 / 27)
}

const layers = computed(() => deriveLayers(mixedHex.value, 3))

/** 演示用的「最近 12 天」，用来展示浪形随日期变化 */
const demoDays = computed(() =>
  Array.from({ length: 12 }, (_, i) => {
    const d = new Date()
    d.setDate(d.getDate() - (11 - i))
    const iso = `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(
      d.getDate()
    ).padStart(2, '0')}`
    const palette = ['#e8a87c', '#789262', '#4a5d6e', '#c3272b', '#88ada6', '#f47983']
    return {
      date: iso,
      hex: palette[i % palette.length],
      intensity: 20 + ((i * 37) % 75)
    }
  })
)
</script>

<template>
  <div class="lab">
    <header class="head">
      <h1>色彩实验室</h1>
      <p>FR-10 心情色彩混合与命名 · 预览与验收</p>
    </header>

    <div class="cols">
      <section class="card">
        <h2>① 选择色块</h2>
        <ColorPicker v-model="picked" />
      </section>

      <section class="card result">
        <h2>② 混合结果</h2>
        <div class="preview">
          <TideSea :hex="mixedHex" :intensity="intensity" size="lg" :radius="16" />
        </div>
        <div class="hex">{{ mixedHex }}</div>
        <div class="layers">
          <span v-for="(l, i) in layers" :key="i" class="layer" :style="{ background: l }" />
        </div>

        <div class="intensity">
          <label>情绪强度 {{ intensity }}</label>
          <el-slider v-model="intensity" :min="0" :max="100" />
        </div>
      </section>
    </div>

    <section class="card">
      <h2>③ 潮汐图形 · 不同强度的海面</h2>
      <p class="note">同一颜色，强度不同 → 海面高度与浪幅不同。这样「今天过得多满」不用读数字也看得出来。</p>
      <div class="sea-row">
        <div v-for="v in [10, 30, 50, 70, 90]" :key="v" class="sea-cell">
          <TideSea :hex="mixedHex" :intensity="v" size="md" />
          <span>强度 {{ v }}</span>
        </div>
      </div>
    </section>

    <section class="card">
      <h2>④ 最近 12 天</h2>
      <p class="note">日期决定浪形相位，所以每天的海面都不一样，但同一天重看永远一样。</p>
      <div class="days">
        <div v-for="d in demoDays" :key="d.date" class="day">
          <TideSea :hex="d.hex" :intensity="d.intensity" :date="d.date" size="sm" :radius="8" />
          <span class="d">{{ d.date.slice(5) }}</span>
        </div>
      </div>
    </section>
  </div>
</template>

<style scoped>
.lab {
  max-width: 1000px;
  margin: 0 auto;
  padding: var(--tide-space-5);
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-4);
}

.head h1 {
  margin: 0 0 4px;
  font-size: var(--tide-font-2xl);
}

.head p {
  margin: 0;
  color: var(--tide-text-muted);
  font-size: var(--tide-font-sm);
}

.cols {
  display: grid;
  grid-template-columns: 1.3fr 1fr;
  gap: var(--tide-space-4);
}

.card {
  padding: var(--tide-space-4);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-lg);
  background: var(--tide-surface);
}

.card h2 {
  margin: 0 0 var(--tide-space-3);
  font-size: var(--tide-font-lg);
}

.note {
  margin: 0 0 var(--tide-space-3);
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.preview {
  border-radius: 16px;
  overflow: hidden;
}

.hex {
  margin-top: var(--tide-space-3);
  font-family: var(--tide-font-mono, monospace);
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.layers {
  display: flex;
  gap: 6px;
  margin-top: var(--tide-space-2);
}

.layer {
  flex: 1;
  height: 10px;
  border-radius: 4px;
}

.intensity {
  margin-top: var(--tide-space-4);
}

.intensity label {
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.sea-row {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: var(--tide-space-3);
}

.sea-cell {
  display: flex;
  flex-direction: column;
  gap: 6px;
  align-items: center;
  font-size: var(--tide-font-xs);
  color: var(--tide-text-muted);
}

.days {
  display: grid;
  grid-template-columns: repeat(12, 1fr);
  gap: var(--tide-space-2);
}

.day {
  display: flex;
  flex-direction: column;
  gap: 4px;
  align-items: center;
}

.day .d {
  font-size: 10px;
  color: var(--tide-text-muted);
  font-variant-numeric: tabular-nums;
}

@media (max-width: 900px) {
  .cols {
    grid-template-columns: 1fr;
  }
  .sea-row,
  .days {
    grid-template-columns: repeat(auto-fill, minmax(60px, 1fr));
  }
}
</style>
