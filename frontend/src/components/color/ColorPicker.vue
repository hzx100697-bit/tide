<script setup lang="ts">
/**
 * 色盘选择器（FR-10 第 1、2 步）。
 *
 * 四象限对应 Yale Mood Meter：横轴效价（不愉快→愉快），纵轴唤醒度（低→高）。
 * 每个象限给出 3 个候选色，用户最多选 4 个，每个可调权重。
 *
 * 【为什么只给固定候选色，不让用户自由取色】
 * 自由取色会让「色名匹配」失去意义——用户随便拖一个色，系统只能给出
 * 一个勉强的名字，体验反而更差。给固定色块，是为了保证每个色块
 * 都能落到一个有名字、有语义的颜色上。
 */
import { computed, ref } from 'vue'

export interface PaletteSwatch {
  hex: string
  label: string
}

/** 四象限候选色：取自色名库中语义明确的代表色 */
const QUADRANTS: { key: string; label: string; hint: string; swatches: PaletteSwatch[] }[] = [
  {
    key: 'pleasant-active',
    label: '愉快',
    hint: '有劲、想做事',
    swatches: [
      { hex: '#e8a87c', label: '落日橙' },
      { hex: '#ffa631', label: '杏黄' },
      { hex: '#f47983', label: '桃红' }
    ]
  },
  {
    key: 'pleasant-calm',
    label: '平静',
    hint: '稳、不吵',
    swatches: [
      { hex: '#789262', label: '竹青' },
      { hex: '#88ada6', label: '水色' },
      { hex: '#c0ebd7', label: '青白' }
    ]
  },
  {
    key: 'unpleasant-active',
    label: '烦躁',
    hint: '紧、坐不住',
    swatches: [
      { hex: '#c3272b', label: '朱砂' },
      { hex: '#cb3a56', label: '茜色' },
      { hex: '#8f4b4e', label: '檀紫' }
    ]
  },
  {
    key: 'unpleasant-calm',
    label: '低落',
    hint: '沉、没力',
    swatches: [
      { hex: '#4a5d6e', label: '黛蓝' },
      { hex: '#50616d', label: '墨色' },
      { hex: '#8a9ba8', label: '灰蓝' }
    ]
  }
]

const props = defineProps<{
  modelValue: { hex: string; weight: number }[]
}>()

const emit = defineEmits<{
  'update:modelValue': [value: { hex: string; weight: number }[]]
}>()

const MAX = 4

const selected = computed(() => props.modelValue)

function isSelected(hex: string) {
  return selected.value.some((s) => s.hex === hex)
}

function toggle(hex: string) {
  if (isSelected(hex)) {
    emit('update:modelValue', selected.value.filter((s) => s.hex !== hex))
    return
  }
  if (selected.value.length >= MAX) return
  emit('update:modelValue', [...selected.value, { hex, weight: 1 }])
}

function setWeight(hex: string, weight: number) {
  emit(
    'update:modelValue',
    selected.value.map((s) => (s.hex === hex ? { ...s, weight } : s))
  )
}

const full = computed(() => selected.value.length >= MAX)
</script>

<template>
  <div class="picker">
    <div class="grid">
      <section v-for="q in QUADRANTS" :key="q.key" class="quad">
        <header>
          <span class="q-label">{{ q.label }}</span>
          <span class="q-hint">{{ q.hint }}</span>
        </header>
        <div class="swatches">
          <button
            v-for="s in q.swatches"
            :key="s.hex"
            type="button"
            class="swatch"
            :class="{ on: isSelected(s.hex), dim: full && !isSelected(s.hex) }"
            :style="{ background: s.hex }"
            :disabled="full && !isSelected(s.hex)"
            :aria-pressed="isSelected(s.hex)"
            @click="toggle(s.hex)"
          >
            <span class="name">{{ s.label }}</span>
          </button>
        </div>
      </section>
    </div>

    <p class="tip">
      最多选 {{ MAX }} 个色块<template v-if="full">（已达上限）</template>
      <template v-else-if="selected.length === 0">，先选一个</template>
    </p>

    <div v-if="selected.length > 1" class="weights">
      <div v-for="s in selected" :key="s.hex" class="weight-row">
        <span class="dot" :style="{ background: s.hex }" />
        <el-slider
          :model-value="s.weight"
          :min="0.2"
          :max="3"
          :step="0.2"
          :show-tooltip="false"
          class="slider"
          @update:model-value="(v: number) => setWeight(s.hex, v)"
        />
        <span class="w-val">{{ s.weight.toFixed(1) }}</span>
      </div>
    </div>
  </div>
</template>

<style scoped>
.grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: var(--tide-space-3);
}

.quad {
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

header {
  display: flex;
  align-items: baseline;
  gap: var(--tide-space-2);
  margin-bottom: var(--tide-space-2);
}

.q-label {
  font-size: var(--tide-font-sm);
  font-weight: 600;
  color: var(--tide-text);
}

.q-hint {
  font-size: var(--tide-font-xs);
  color: var(--tide-text-muted);
}

.swatches {
  display: flex;
  gap: var(--tide-space-2);
}

.swatch {
  flex: 1;
  aspect-ratio: 1;
  border: 2px solid transparent;
  border-radius: 10px;
  cursor: pointer;
  position: relative;
  transition: transform 0.15s, box-shadow 0.15s, opacity 0.15s;
  padding: 0;
  overflow: hidden;
}

.swatch:hover:not(:disabled) {
  transform: translateY(-2px);
  box-shadow: 0 4px 12px rgb(0 0 0 / 12%);
}

.swatch.on {
  border-color: var(--tide-text);
  box-shadow: 0 0 0 2px var(--tide-surface), 0 0 0 4px var(--tide-text);
}

.swatch.dim {
  opacity: 0.3;
}

.swatch .name {
  position: absolute;
  inset: auto 0 0 0;
  padding: 2px 0;
  font-size: 10px;
  line-height: 1.4;
  color: #fff;
  background: rgb(0 0 0 / 28%);
  text-shadow: 0 1px 2px rgb(0 0 0 / 35%);
}

.tip {
  margin: var(--tide-space-3) 0 0;
  font-size: var(--tide-font-xs);
  color: var(--tide-text-muted);
}

.weights {
  margin-top: var(--tide-space-3);
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
}

.weight-row {
  display: flex;
  align-items: center;
  gap: var(--tide-space-3);
}

.dot {
  width: 14px;
  height: 14px;
  border-radius: 50%;
  flex: none;
  border: 1px solid rgb(0 0 0 / 10%);
}

.slider {
  flex: 1;
}

.w-val {
  width: 28px;
  font-size: var(--tide-font-xs);
  color: var(--tide-text-muted);
  text-align: right;
  font-variant-numeric: tabular-nums;
}

@media (max-width: 560px) {
  .grid {
    grid-template-columns: 1fr;
  }
}
</style>
