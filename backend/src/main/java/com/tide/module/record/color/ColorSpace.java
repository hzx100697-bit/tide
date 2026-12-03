package com.tide.module.record.color;

/**
 * sRGB ↔ CIE Lab 转换与色差计算（FR-10 第 3、5 步）。
 *
 * <p><b>为什么不在 RGB 空间直接平均</b>：RGB 是设备相关的非线性编码，
 * 数值上的「中间」不等于视觉上的「中间」。红 + 绿各半，RGB 平均得到 #808000
 * 那样一团脏褐色；而人眼期待的是偏橙或偏橄榄的自然过渡。
 * 用户每次混色都趋近同一个灰褐，功能立刻失去意义——「今天的心情是脏兮兮的褐色」
 * 显然不是他想表达的东西。
 *
 * <p>CIE Lab 的设计目标就是<b>感知均匀</b>：两个点的数值距离近似人眼感受到的差异。
 * 因此在这里做线性插值，得到的中间色才是「看起来正好在两者之间」。
 *
 * <p>实现细节上两处容易出错，都在下面注释中标出：
 * sRGB 的<b>伽马编码</b>必须先解开再做矩阵运算，以及 XYZ→Lab 的
 * <b>分段函数拐点</b>（(6/29)³ ≈ 0.008856）。
 */
public final class ColorSpace {

    private ColorSpace() {
    }

    /** D65 标准光源白点 */
    private static final double XN = 0.95047;
    private static final double YN = 1.00000;
    private static final double ZN = 1.08883;

    /** XYZ→Lab 分段函数的拐点，不能写成 0.008856 之后又用另一个阈值 */
    private static final double EPSILON = 216.0 / 24389.0;   // ≈ 0.008856
    private static final double KAPPA = 24389.0 / 27.0;      // ≈ 903.3

    /**
     * HEX → Lab。接受 #RGB 与 #RRGGBB，大小写不限。
     *
     * @throws IllegalArgumentException 格式非法
     */
    public static LabColor hexToLab(String hex) {
        int[] rgb = parseHex(hex);
        return rgbToLab(rgb[0], rgb[1], rgb[2]);
    }

    /** 8 位分量 → Lab */
    public static LabColor rgbToLab(int r, int g, int b) {
        double rl = srgbToLinear(r / 255.0);
        double gl = srgbToLinear(g / 255.0);
        double bl = srgbToLinear(b / 255.0);

        // sRGB(D65) → XYZ，矩阵系数取自 IEC 61966-2-1
        double x = rl * 0.4124564 + gl * 0.3575761 + bl * 0.1804375;
        double y = rl * 0.2126729 + gl * 0.7151522 + bl * 0.0721750;
        double z = rl * 0.0193339 + gl * 0.1191920 + bl * 0.9503041;

        double fx = labF(x / XN);
        double fy = labF(y / YN);
        double fz = labF(z / ZN);

        return new LabColor(
                116.0 * fy - 16.0,
                500.0 * (fx - fy),
                200.0 * (fy - fz));
    }

    /** Lab → HEX（小写，形如 #a1b2c3） */
    public static String labToHex(LabColor lab) {
        int[] rgb = labToRgb(lab);
        return String.format("#%02x%02x%02x", rgb[0], rgb[1], rgb[2]);
    }

    /** Lab → sRGB 8 位分量。超出色域的分量会被裁剪到 0~255。 */
    public static int[] labToRgb(LabColor lab) {
        double fy = (lab.l() + 16.0) / 116.0;
        double fx = fy + lab.a() / 500.0;
        double fz = fy - lab.b() / 200.0;

        double x = XN * labFInv(fx);
        double y = YN * labFInv(fy);
        double z = ZN * labFInv(fz);

        // XYZ → 线性 sRGB
        double rl = x * 3.2404542 + y * -1.5371385 + z * -0.4985314;
        double gl = x * -0.9692660 + y * 1.8760108 + z * 0.0415560;
        double bl = x * 0.0556434 + y * -0.2040259 + z * 1.0572252;

        return new int[]{
                clamp8(linearToSrgb(rl)),
                clamp8(linearToSrgb(gl)),
                clamp8(linearToSrgb(bl))
        };
    }

    /**
     * 在 Lab 空间按权重线性插值混合（FR-10 第 3 步）。
     *
     * <p>权重之和不必等于 1，内部会归一化——调用方更可能传「点击次数」这类原始值。
     * 全零权重按等权处理，否则会除零。
     *
     * @param labs    各颜色
     * @param weights 对应权重，长度须与 labs 一致
     */
    public static LabColor mix(java.util.List<LabColor> labs, double[] weights) {
        if (labs == null || labs.isEmpty()) {
            throw new IllegalArgumentException("至少需要一个颜色");
        }
        if (weights != null && weights.length != labs.size()) {
            throw new IllegalArgumentException("权重数量与颜色数量不一致");
        }

        double total = 0;
        if (weights != null) {
            for (double w : weights) {
                total += Math.max(w, 0);
            }
        }
        boolean useEqual = weights == null || total <= 0;

        double l = 0;
        double a = 0;
        double b = 0;
        for (int i = 0; i < labs.size(); i++) {
            double w = useEqual ? 1.0 / labs.size() : Math.max(weights[i], 0) / total;
            LabColor c = labs.get(i);
            l += c.l() * w;
            a += c.a() * w;
            b += c.b() * w;
        }
        return new LabColor(l, a, b);
    }

    /**
     * CIE76 色差：Lab 空间的欧氏距离。
     *
     * <p>选 CIE76 而非 CIEDE2000：后者对蓝区和低饱和区更准，但公式有 20 多个分支项，
     * 在「从 120 个候选色名里找最接近的一个」这个用途上，两者排序结果几乎一致，
     * 而 CIE76 的实现可以被逐行验证。用更复杂的公式换不来用户能感知的差别。
     * 需求书写的是「CIE76 或 CIEDE2000」，这里取前者并把理由记下来。
     */
    public static double deltaE76(LabColor c1, LabColor c2) {
        double dl = c1.l() - c2.l();
        double da = c1.a() - c2.a();
        double db = c1.b() - c2.b();
        return Math.sqrt(dl * dl + da * da + db * db);
    }

    /* ---------------- 内部工具 ---------------- */

    /** sRGB 伽马解码：把编码值还原成线性光强 */
    private static double srgbToLinear(double c) {
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    /** sRGB 伽马编码：线性光强 → 编码值 */
    private static double linearToSrgb(double c) {
        return c <= 0.0031308 ? c * 12.92 : 1.055 * Math.pow(c, 1.0 / 2.4) - 0.055;
    }

    private static double labF(double t) {
        return t > EPSILON ? Math.cbrt(t) : (KAPPA * t + 16.0) / 116.0;
    }

    private static double labFInv(double t) {
        double t3 = t * t * t;
        return t3 > EPSILON ? t3 : (116.0 * t - 16.0) / KAPPA;
    }

    private static int clamp8(double v) {
        int i = (int) Math.round(v * 255.0);
        return Math.max(0, Math.min(255, i));
    }

    private static int[] parseHex(String hex) {
        if (hex == null) {
            throw new IllegalArgumentException("颜色值不能为空");
        }
        String s = hex.trim();
        if (s.startsWith("#")) {
            s = s.substring(1);
        }
        if (s.length() == 3) {
            // #abc → #aabbcc
            s = "" + s.charAt(0) + s.charAt(0)
                    + s.charAt(1) + s.charAt(1)
                    + s.charAt(2) + s.charAt(2);
        }
        if (s.length() != 6) {
            throw new IllegalArgumentException("颜色值格式应为 #RRGGBB：" + hex);
        }
        try {
            return new int[]{
                    Integer.parseInt(s.substring(0, 2), 16),
                    Integer.parseInt(s.substring(2, 4), 16),
                    Integer.parseInt(s.substring(4, 6), 16)
            };
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("颜色值含非法字符：" + hex);
        }
    }
}
