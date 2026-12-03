package com.tide.module.record.color;

/**
 * 一条色名记录（FR-10 第 5、6 步）。
 *
 * @param name     中文色名，如「竹青」
 * @param hex      HEX 参考值
 * @param valence  效价 1~5（Yale Mood Meter 横轴）
 * @param arousal  唤醒度 1~5（纵轴）
 * @param meaning  情绪语义，如「稳、有生机」
 * @param template 解读模板，{name} 会被替换成实际色名
 */
public record ColorName(
        String name,
        String hex,
        int valence,
        int arousal,
        String meaning,
        String template) {

    /** Lab 坐标在构造时算一次，避免每次匹配都重复转换 120+ 个颜色 */
    public LabColor lab() {
        return ColorSpace.hexToLab(hex);
    }
}
