<script setup lang="ts">
/**
 * 潮汐色块（TideSea）。
 *
 * 把「一天的心情」画成一片海面，而不是一块纯色。
 *
 * 【为什么参数里既有 hex 又有 intensity】
 * hex 决定「什么颜色」，intensity 决定「海面多满」。
 * 只看颜色不看强度会丢掉一半信息：同样是一片靛蓝，
 * 强度 20 是「平静的海」，强度 90 是「压过来的海」，两者不该长得一样。
 *
 * 【为什么用 uniqueId 包一层】
 * SVG 里的渐变必须有 id，同一页有几十个色块时 id 会冲突，
 * 导致所有格子都渲染成第一个格子的渐变。用实例序号隔离。
 */
import { computed } from 'vue'
import { deriveLayers, seaFromIntensity, seedFromDate, wavePath } from './sea'

const props = withDefaults(
  defineProps<{
    hex: string
    intensity?: number
    /** 日期，用于让每天的浪形不同；不传则用 hex 派生 */
    date?: string
    /** 圆角，日历格子用小值，详情卡用大值 */
    radius?: number
    /** 尺寸：小=日历格，中=列表，大=详情 */
    size?: 'sm' | 'md' | 'lg'
  }>(),
  { intensity: 50, radius: 10, size: 'md' }
)

/** 每个实例一个唯一 id，避免同页多个 SVG 的渐变互相覆盖 */
let seq = 0
const uid = `sea${++seq}`

const W = 100
const H = 100

const sea = computed(() => seaFromIntensity(props.intensity))
const layers = computed(() => deriveLayers(props.hex, sea.value.layerCount))

/** 相位由日期决定：同一天恒定，不同天错开 */
const phase = computed(() => {
  const seed = seedFromDate(props.date ?? props.hex)
  return (seed % 1000) / 1000 * Math.PI * 2
})

/** 三条波：最深的在后，最浅的在前，形成纵深 */
const paths = computed(() => {
  const { baseYRatio, ampRatio } = sea.value
  const baseY = H * baseYRatio
  const amp = H * ampRatio
  return [
    wavePath(W, H, baseY + amp * 0.9, amp * 0.85, phase.value + 0.9, 1.4),
    wavePath(W, H, baseY + amp * 0.3, amp, phase.value + 0.3, 1.7),
    wavePath(W, H, baseY - amp * 0.4, amp * 1.1, phase.value, 2.0)
  ]
})

/** 尺寸对应的字号与内边距，让色名在小格子里也不至于挤成一团 */
const dims = computed(() => {
  switch (props.size) {
    case 'sm':
      return { showText: false, fontSize: 0 }
    case 'lg':
      return { showText: true, fontSize: 13 }
    default:
      return { showText: true, fontSize: 10 }
  }
})
</script>

<template>
  <div class="tide-sea" :class="`is-${size}`">
    <svg
      :viewBox="`0 0 ${W} ${H}`"
      preserveAspectRatio="none"
      role="img"
      :aria-label="`心情色 ${hex}`"
    >
      <defs>
        <linearGradient :id="`${uid}-bg`" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" :stop-color="layers[0]" stop-opacity="0.35" />
          <stop offset="100%" :stop-color="layers[0]" stop-opacity="0.12" />
        </linearGradient>
        <clipPath :id="`${uid}-clip`">
          <rect :x="0" :y="0" :width="W" :height="H" :rx="radius" />
        </clipPath>
      </defs>

      <g :clip-path="`url(#${uid}-clip)`">
        <!-- 底色：极淡的同色系，让空白处不是死白 -->
        <rect :width="W" :height="H" :fill="`url(#${uid}-bg)`" />

        <!-- 三层波面，由深到浅，最后落在混合色本身上 -->
        <path :d="paths[0]" :fill="layers[0]" opacity="0.55" />
        <path :d="paths[1]" :fill="layers[1]" opacity="0.72" />
        <path :d="paths[2]" :fill="layers[2]" />

        <!-- 浪尖高光：一小段浅色弧线，让水面「有水感」而不是色块 -->
        <path
          :d="paths[2]"
          fill="none"
          stroke="#ffffff"
          stroke-opacity="0.28"
          stroke-width="1.4"
          stroke-linejoin="round"
        />
      </g>

      <rect
        :x="0.5"
        :y="0.5"
        :width="W - 1"
        :height="H - 1"
        :rx="radius"
        fill="none"
        stroke="currentColor"
        stroke-opacity="0.08"
      />
    </svg>
  </div>
</template>

<style scoped>
.tide-sea {
  position: relative;
  width: 100%;
  aspect-ratio: 1;
  border-radius: inherit;
  overflow: hidden;
  color: var(--tide-text);
}

.tide-sea svg {
  display: block;
  width: 100%;
  height: 100%;
}

/* 小尺寸只做色块标识，不塞文字——32px 里放字只会糊成一团 */
.tide-sea.is-sm {
  aspect-ratio: 1;
}
</style>
