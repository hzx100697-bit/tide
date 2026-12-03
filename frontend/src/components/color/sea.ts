/**
 * 潮汐图形的绘制算法（与 Vue 解耦，便于单独测试与复用）。
 *
 * 【为什么不用现成图表库】
 * 这里要的不是「数据可视化」，而是「今天的心情长什么样」。
 * ECharts 之类工具的画布很难在 32px 的日历格子里保持可辨识，
 * 而自绘 SVG 可以在任意尺寸下降采样，且零依赖、零运行时开销。
 *
 * 【核心思路】
 * 把「情绪强度」映射成「潮位高度」，把一个日期映射成「浪形相位」。
 * 于是同一天永远画出同一片海面（可复现），而不同日期的波纹错开，
 * 让人一眼能看出「这是不同的一天」。
 */

/** sRGB → HSL 的色相（0~360），用于生成同色系的深浅层次 */
function toHsl(hex: string): { h: number; s: number; l: number } {
  const n = parseInt(hex.replace('#', ''), 16)
  const r = ((n >> 16) & 255) / 255
  const g = ((n >> 8) & 255) / 255
  const b = (n & 255) / 255
  const max = Math.max(r, g, b)
  const min = Math.min(r, g, b)
  const l = (max + min) / 2
  let h = 0
  let s = 0
  if (max !== min) {
    const d = max - min
    s = l > 0.5 ? d / (2 - max - min) : d / (max + min)
    if (max === r) h = ((g - b) / d + (g < b ? 6 : 0)) / 6
    else if (max === g) h = ((b - r) / d + 2) / 6
    else h = ((r - g) / d + 4) / 6
  }
  return { h: h * 360, s: s * 100, l: l * 100 }
}

/**
 * 由混合色派生出一组同色系色阶。
 *
 * 【为什么要派生而不是直接用混合色】
 * 一片海面如果只有一种颜色，看起来就是一个色块加了条曲线，没有层次。
 * 真实水面的层次来自「同一色相在不同深度上的明度差」。
 * 所以固定色相，只拉开明度与饱和度，得到的层次既统一又有深度。
 */
export function deriveLayers(hex: string, count = 3): string[] {
  const { h, s, l } = toHsl(hex)
  const layers: string[] = []
  for (let i = 0; i < count; i++) {
    // 由浅到深：明度递降，饱和度微升（深水更饱和，符合视觉经验）
    const lightness = Math.min(92, Math.max(18, l + (count - 1 - i) * 9))
    const saturation = Math.min(88, Math.max(22, s + i * 4))
    layers.push(`hsl(${h.toFixed(0)} ${saturation.toFixed(0)}% ${lightness.toFixed(0)}%)`)
  }
  return layers
}

/**
 * 把日期转成浪形相位。
 *
 * 【为什么不用 hash 取模】
 * 最初用 `hash % 1000` 当相位，实测相邻日期只差 0.006 弧度——
 * 因为 "2026-12-01" 与 "2026-12-02" 的 hash 差异本来就小，
 * 取模后仍然挨得很近，画出来每天的海面几乎一模一样，
 * 「每天不同」这个设计意图直接落空。这类 bug 不会报错，
 * 只会让人以为「这个功能就这样」，很难被发现。
 *
 * 【改用黄金角步进】
 * 相位 = 距纪元的天数 × 137.508°（黄金角）。相邻日期固定错开 137.5°，
 * 视觉上差异明显，且因为 137.5/360 是无理数近似，很长时间内不会重复。
 * 这正是叶序（phyllotaxis）用同一个数排布叶子的原因：均匀且不聚集。
 */
export function seedFromDate(date: string): number {
  const ms = Date.parse(`${date}T00:00:00`)
  // 解析失败时退回字符串 hash，保证不崩
  const dayIndex = Number.isNaN(ms)
    ? (() => {
        let h = 0
        for (let i = 0; i < date.length; i++) h = (h * 31 + date.charCodeAt(i)) | 0
        return Math.abs(h)
      })()
    : Math.round(ms / 86400000)

  const GOLDEN_DEG = 137.508
  const degrees = (dayIndex * GOLDEN_DEG) % 360
  return (degrees / 360) * Math.PI * 2
}

/**
 * 生成一条波浪的 SVG path。
 *
 * @param width   画布宽
 * @param height  画布高
 * @param baseY   浪面基准线（越大越靠下，代表潮位低）
 * @param amp     振幅，由情绪强度决定
 * @param phase   相位，由日期决定，让每天浪形不同
 * @param waves   完整波形个数
 */
export function wavePath(
  width: number,
  height: number,
  baseY: number,
  amp: number,
  phase: number,
  waves = 1.6
): string {
  const steps = 48
  const points: string[] = []
  for (let i = 0; i <= steps; i++) {
    const x = (width / steps) * i
    const t = i / steps
    // 两个不同频率的正弦叠加：纯正弦看起来太规整，像数学题；
    // 叠一个高频小幅的分量后，浪形才有「水面」的不规则感
    const y =
      baseY +
      Math.sin(t * Math.PI * 2 * waves + phase) * amp +
      Math.sin(t * Math.PI * 2 * waves * 2.7 + phase * 1.6) * amp * 0.32
    points.push(`${i === 0 ? 'M' : 'L'}${x.toFixed(1)},${y.toFixed(1)}`)
  }
  // 闭合到底部，形成可填充的色块
  points.push(`L${width},${height}`, `L0,${height}`, 'Z')
  return points.join(' ')
}

/**
 * 由情绪强度（0~100）算出浪面参数。
 *
 * 【映射的用意】
 * 强度高 → 浪高、基准线高、层次多，画面「满」；
 * 强度低 → 浪平、基准线低、画面「空」。
 * 用户不需要读数字，看海的起伏就知道今天的状态。
 */
export function seaFromIntensity(intensity: number): {
  baseYRatio: number
  ampRatio: number
  layerCount: number
} {
  const v = Math.min(100, Math.max(0, intensity))
  const t = v / 100
  return {
    // 强度越高，海面越「涨」，基准线越靠近顶部
    baseYRatio: 0.72 - t * 0.3,
    // 振幅随强度增长，但留一点底噪（平静的水面也有微波）
    ampRatio: 0.02 + t * 0.1,
    layerCount: v < 25 ? 2 : 3
  }
}
