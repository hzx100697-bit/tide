<script setup lang="ts">
import { computed } from 'vue'
import { Check } from '@element-plus/icons-vue'
import { useThemeStore } from '@/stores/theme'

/**
 * 外观页（4.5 节 / ADR-10）。
 *
 * 换肤的实现只改 :root 上的 CSS 变量，不遍历 DOM、不加载多套样式表。
 * 这样做的直接收益：主题数量与首屏体积解耦，新增主题只是多几条变量。
 *
 * 字号缩放用 --tide-font-scale 一个变量驱动全部字号，
 * 而不是给每个字号单独乘一遍——后者漏改一处就会出现「标题放大了正文没放大」。
 */

const theme = useThemeStore()

const presets = [
  { code: 'ocean', name: '海面', desc: '偏冷的中蓝，长时间阅读不刺眼', colors: ['#3B7EA1', '#6BA8A9', '#F7FAFC'] },
  { code: 'dawn', name: '破晓', desc: '暖橙调，适合晚间或情绪偏低时使用', colors: ['#D98E73', '#E8B4A0', '#FDF9F5'] },
  { code: 'forest', name: '林间', desc: '低饱和绿，视觉压力最小', colors: ['#4A7C59', '#89B39A', '#F5F9F5'] },
  { code: 'midnight', name: '深夜', desc: '深色底，适合夜间使用', colors: ['#6B8CAE', '#8FA9C4', '#1A1F26'] }
]

const fontOptions = [
  { v: 0.9, label: '小' },
  { v: 1, label: '标准' },
  { v: 1.15, label: '大' },
  { v: 1.3, label: '更大' },
  { v: 1.5, label: '最大' }
]

const currentFont = computed(() => {
  const hit = fontOptions.find((f) => Math.abs(f.v - theme.fontScale) < 0.01)
  return hit?.label ?? '自定义'
})

function pick(code: string) {
  if (theme.preset === code) return
  theme.setPreset(code)
}
</script>

<template>
  <div class="theme-page">
    <header class="head">
      <h1>外观</h1>
      <p class="sub">
        配色和字号只影响显示，不影响任何功能与数据。
        <strong>改错了随时可以改回来。</strong>
      </p>
    </header>

    <section class="block">
      <h2>配色</h2>
      <p class="block-hint">
        四套预设都由同一组变量驱动。<strong>选一个看得最舒服的就好</strong>，没有「推荐值」。
      </p>

      <div class="presets">
        <button
          v-for="p in presets"
          :key="p.code"
          class="preset"
          :class="{ active: theme.preset === p.code }"
          @click="pick(p.code)"
        >
          <div class="swatches">
            <span v-for="(c, i) in p.colors" :key="i" class="swatch" :style="{ background: c }" />
          </div>
          <div class="preset-body">
            <div class="preset-title">
              {{ p.name }}
              <el-icon v-if="theme.preset === p.code" class="check"><Check /></el-icon>
            </div>
            <p>{{ p.desc }}</p>
          </div>
        </button>
      </div>
    </section>

    <section class="block">
      <h2>明暗</h2>
      <div class="row">
        <div class="row-main">
          <span class="row-title">{{ theme.dark ? '当前：暗色' : '当前：亮色' }}</span>
          <span class="row-desc">
            暗色会同时调低背景亮度与文字对比度，长时间夜间使用更省眼。
          </span>
        </div>
        <el-switch
          :model-value="theme.dark"
          inline-prompt
          active-text="暗"
          inactive-text="亮"
          @change="theme.toggleDark()"
        />
      </div>
    </section>

    <section class="block">
      <h2>字号</h2>
      <div class="row">
        <div class="row-main">
          <span class="row-title">当前：{{ currentFont }}</span>
          <span class="row-desc">
            放大后用同一段文字实时预览效果。所有页面共用这一个缩放系数。
          </span>
        </div>
      </div>

      <div class="font-opts">
        <button
          v-for="f in fontOptions"
          :key="f.v"
          class="font-opt"
          :class="{ active: Math.abs(theme.fontScale - f.v) < 0.01 }"
          @click="theme.setFontScale(f.v)"
        >
          {{ f.label }}
        </button>
      </div>

      <div class="preview">
        <p class="preview-title">预览</p>
        <p>
          这是一段示例文字，用来检查字号是否合适。如果你需要凑近才能看清，
          就再调大一档——不需要迁就默认值。
        </p>
        <p class="preview-sm">小字示例：配额说明、时间戳等辅助信息会按比例缩小。</p>
      </div>
    </section>

    <section class="block">
      <h2>为什么这样实现</h2>
      <p class="tech-note">
        换肤只改 CSS 变量（<code>:root</code> 上的几个自定义属性），
        全站自动生效，不重新渲染组件树，也不额外下载样式文件。
        这样主题数量增加时，首屏体积不变——代价是无法做「同一屏内两种主题」的效果，
        本项目不需要这种效果。
      </p>
      <p class="tech-note">
        你的选择保存在本地浏览器（localStorage），不上传服务器。
        换设备需要重选一次。
      </p>
    </section>
  </div>
</template>

<style scoped>
.theme-page {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-4);
  max-width: 760px;
}

.head h1 {
  margin: 0 0 6px;
  font-size: var(--tide-font-xl);
}

.head .sub {
  margin: 0;
  font-size: var(--tide-font-sm);
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.head .sub strong {
  color: var(--tide-primary);
}

.block {
  padding: var(--tide-space-3);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius);
  background: var(--tide-surface);
}

.block h2 {
  margin: 0 0 6px;
  font-size: var(--tide-font-base);
  font-weight: 600;
}

.block-hint {
  margin: 0 0 var(--tide-space-3);
  font-size: 12px;
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.block-hint strong {
  color: var(--tide-text);
}

.presets {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(200px, 1fr));
  gap: var(--tide-space-2);
}

.preset {
  display: flex;
  flex-direction: column;
  gap: var(--tide-space-2);
  padding: var(--tide-space-2);
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-sm);
  background: transparent;
  text-align: left;
  cursor: pointer;
  transition: all 0.16s;
}

.preset:hover {
  border-color: var(--tide-primary);
}

.preset.active {
  border-color: var(--tide-primary);
  box-shadow: 0 0 0 2px color-mix(in srgb, var(--tide-primary) 20%, transparent);
}

.swatches {
  display: flex;
  height: 36px;
  border-radius: 6px;
  overflow: hidden;
}

.swatch {
  flex: 1;
}

.preset-body {
  padding: 0 2px 4px;
}

.preset-title {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: var(--tide-font-sm);
  font-weight: 600;
  color: var(--tide-text);
}

.check {
  color: var(--tide-primary);
}

.preset-body p {
  margin: 2px 0 0;
  font-size: 11px;
  line-height: 1.6;
  color: var(--tide-text-muted);
}

.row {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: var(--tide-space-3);
}

.row-main {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.row-title {
  font-size: var(--tide-font-sm);
  font-weight: 600;
}

.row-desc {
  font-size: 12px;
  line-height: 1.7;
  color: var(--tide-text-muted);
}

.font-opts {
  display: flex;
  gap: 6px;
  margin-top: var(--tide-space-3);
  flex-wrap: wrap;
}

.font-opt {
  padding: 6px 16px;
  border: 1px solid var(--tide-border);
  border-radius: var(--tide-radius-sm);
  background: transparent;
  color: var(--tide-text-muted);
  font-size: var(--tide-font-sm);
  cursor: pointer;
  transition: all 0.16s;
}

.font-opt:hover {
  border-color: var(--tide-primary);
  color: var(--tide-primary);
}

.font-opt.active {
  border-color: var(--tide-primary);
  background: color-mix(in srgb, var(--tide-primary) 12%, transparent);
  color: var(--tide-primary);
  font-weight: 600;
}

.preview {
  margin-top: var(--tide-space-3);
  padding: var(--tide-space-3);
  border-radius: var(--tide-radius-sm);
  background: color-mix(in srgb, var(--tide-primary) 5%, transparent);
}

.preview-title {
  margin: 0 0 6px;
  font-size: 11px;
  font-weight: 600;
  color: var(--tide-primary);
}

.preview p {
  margin: 0 0 6px;
  line-height: 1.8;
}

.preview .preview-sm {
  margin: 0;
  font-size: var(--tide-font-sm);
  color: var(--tide-text-muted);
}

.tech-note {
  margin: 0 0 var(--tide-space-2);
  font-size: 12px;
  line-height: 1.9;
  color: var(--tide-text-muted);
}

.tech-note:last-child {
  margin-bottom: 0;
}

code {
  padding: 1px 5px;
  border-radius: 3px;
  font-size: 11px;
  font-family: ui-monospace, monospace;
  background: color-mix(in srgb, var(--tide-text-muted) 12%, transparent);
}
</style>
