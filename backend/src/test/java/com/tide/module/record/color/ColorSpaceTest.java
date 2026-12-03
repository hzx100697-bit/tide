package com.tide.module.record.color;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 色彩空间转换的回归测试。
 *
 * <p>这类数学代码有个特点：<b>写错了不会报错，只会给出「看起来也像那么回事」的错误颜色</b>。
 * 矩阵系数抄错一位、伽马指数写成 2.2 而不是 2.4、分段函数的拐点用错，
 * 编译全部通过、页面也能渲染，但整条色彩功能从此是错的，而且没人能一眼看出来。
 * 所以必须拿可查证的参考值钉住。
 *
 * <p>参考值来源：CIE 标准白点、sRGB 规范中红绿蓝三原色的 Lab 坐标。
 */
class ColorSpaceTest {

    /** 比对精度：Lab 各分量的合理舍入误差 */
    private static final double TOL = 0.6;

    @Test
    @DisplayName("纯白 #FFFFFF 应为 L=100, a=0, b=0")
    void whiteIsLabHundred() {
        LabColor lab = ColorSpace.hexToLab("#ffffff");
        assertEquals(100.0, lab.l(), TOL);
        assertEquals(0.0, lab.a(), TOL);
        assertEquals(0.0, lab.b(), TOL);
    }

    @Test
    @DisplayName("纯黑 #000000 应为 L=0")
    void blackIsLabZero() {
        LabColor lab = ColorSpace.hexToLab("#000000");
        assertEquals(0.0, lab.l(), TOL);
    }

    @Test
    @DisplayName("纯红 #FF0000 应为 L≈53.24, a≈80.09, b≈67.20")
    void redMatchesSrgbSpec() {
        LabColor lab = ColorSpace.hexToLab("#ff0000");
        assertEquals(53.24, lab.l(), TOL);
        assertEquals(80.09, lab.a(), TOL);
        assertEquals(67.20, lab.b(), TOL);
    }

    @Test
    @DisplayName("纯绿 #00FF00 应为 L≈87.73, a≈-86.18, b≈83.18")
    void greenMatchesSrgbSpec() {
        LabColor lab = ColorSpace.hexToLab("#00ff00");
        assertEquals(87.73, lab.l(), TOL);
        assertEquals(-86.18, lab.a(), TOL);
        assertEquals(83.18, lab.b(), TOL);
    }

    @Test
    @DisplayName("纯蓝 #0000FF 应为 L≈32.30, a≈79.19, b≈-107.86")
    void blueMatchesSrgbSpec() {
        LabColor lab = ColorSpace.hexToLab("#0000ff");
        assertEquals(32.30, lab.l(), TOL);
        assertEquals(79.19, lab.a(), TOL);
        assertEquals(-107.86, lab.b(), TOL);
    }

    @Test
    @DisplayName("HEX 往返转换应还原原色")
    void hexRoundTripIsStable() {
        String[] samples = {"#e8a87c", "#4a5d6e", "#789262", "#c3272b", "#eef0f1"};
        for (String hex : samples) {
            LabColor lab = ColorSpace.hexToLab(hex);
            String back = ColorSpace.labToHex(lab);
            assertEquals(hex, back, "往返转换失真：" + hex + " → " + back);
        }
    }

    @Test
    @DisplayName("#RGB 简写应与 #RRGGBB 等价")
    void shortHexIsEquivalent() {
        assertEquals(ColorSpace.hexToLab("#ffffff"), ColorSpace.hexToLab("#fff"));
        assertEquals(ColorSpace.hexToLab("#000000"), ColorSpace.hexToLab("#000"));
    }

    @Test
    @DisplayName("同输入必得同输出（FR-10 验收：可复现）")
    void mixingIsDeterministic() {
        List<LabColor> labs = List.of(
                ColorSpace.hexToLab("#e8a87c"),
                ColorSpace.hexToLab("#4a5d6e"));
        double[] weights = {0.7, 0.3};

        String first = ColorSpace.labToHex(ColorSpace.mix(labs, weights));
        for (int i = 0; i < 20; i++) {
            String again = ColorSpace.labToHex(ColorSpace.mix(labs, weights));
            assertEquals(first, again, "混合结果不稳定：" + first + " vs " + again);
        }
    }

    @Test
    @DisplayName("两色等权混合结果应落在两者之间（Lab 感知中点）")
    void mixLandsBetween() {
        LabColor a = ColorSpace.hexToLab("#000000"); // L=0
        LabColor b = ColorSpace.hexToLab("#ffffff"); // L=100
        LabColor mid = ColorSpace.mix(List.of(a, b), new double[]{1, 1});
        // Lab 的 L 是感知均匀的，中点的 L 应是 50 而不是 sRGB 的 0.5^0.45 那种偏移值
        assertEquals(50.0, mid.l(), 0.5);
    }

    @Test
    @DisplayName("红绿混合不应塌陷成脏褐（与 RGB 平均对比）")
    void redGreenMixDoesNotCollapseToMud() {
        LabColor red = ColorSpace.hexToLab("#ff0000");
        LabColor green = ColorSpace.hexToLab("#00ff00");
        LabColor mixed = ColorSpace.mix(List.of(red, green), new double[]{1, 1});
        int[] rgb = ColorSpace.labToRgb(mixed);

        // RGB 直接平均会得到 (128,128,0) —— 橄榄褐，饱和度塌陷
        int rgbAverageDelta = Math.abs(rgb[0] - 128) + Math.abs(rgb[1] - 128) + Math.abs(rgb[2] - 0);
        assertTrue(rgbAverageDelta > 30,
                "Lab 混合结果不应等于 RGB 平均 (128,128,0)，实际得到 ("
                        + rgb[0] + "," + rgb[1] + "," + rgb[2] + ")");
    }

    @Test
    @DisplayName("权重归一化：传任意倍数不影响结果")
    void weightsAreNormalized() {
        List<LabColor> labs = List.of(
                ColorSpace.hexToLab("#e8a87c"),
                ColorSpace.hexToLab("#4a5d6e"));
        String a = ColorSpace.labToHex(ColorSpace.mix(labs, new double[]{1, 1}));
        String b = ColorSpace.labToHex(ColorSpace.mix(labs, new double[]{100, 100}));
        String c = ColorSpace.labToHex(ColorSpace.mix(labs, new double[]{0.01, 0.01}));
        assertEquals(a, b);
        assertEquals(a, c);
    }

    @Test
    @DisplayName("全零权重按等权处理，不除零")
    void zeroWeightsFallBackToEqual() {
        List<LabColor> labs = List.of(
                ColorSpace.hexToLab("#e8a87c"),
                ColorSpace.hexToLab("#4a5d6e"));
        String zero = ColorSpace.labToHex(ColorSpace.mix(labs, new double[]{0, 0}));
        String equal = ColorSpace.labToHex(ColorSpace.mix(labs, new double[]{1, 1}));
        assertEquals(equal, zero);
    }

    @Test
    @DisplayName("ΔE：同色为 0，差异越大值越大")
    void deltaEBehavior() {
        LabColor white = ColorSpace.hexToLab("#ffffff");
        assertEquals(0.0, ColorSpace.deltaE76(white, white), 1e-9);

        LabColor gray = ColorSpace.hexToLab("#cccccc");
        LabColor black = ColorSpace.hexToLab("#000000");
        assertTrue(ColorSpace.deltaE76(white, gray) < ColorSpace.deltaE76(white, black));
    }
}
