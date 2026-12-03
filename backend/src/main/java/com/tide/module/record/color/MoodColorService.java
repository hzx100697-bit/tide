package com.tide.module.record.color;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 心情色彩混合与命名（FR-10）。
 *
 * <p>把「选了几个色块」变成「今天你的心情是什么颜色」。
 *
 * <p><b>匹配策略</b>：先在候选集里按象限筛一遍，再按 Lab 色差取最小。
 * 少了象限筛选会出错——色差只看数值，而「愉快」象限里确实存在一个
 * 数值上很接近「低落色」的浅灰，直接取全局最小会给出语义相反的色名。
 * 象限筛选保证了「名字的情绪方向」和「用户选的色块方向」一致。
 *
 * <p>但象限筛选只做粗筛，不能替代色差：同一象限里有几十个色名，
 * 全取第一个会出现「很淡的粉叫朱砂」。两步都得做。
 */
@Slf4j
@Service
public class MoodColorService {

    /**
     * 混合并匹配色名。
     *
     * @param hexes   用户选的色块，1~4 个
     * @param weights 对应权重，可为 null（等权）
     * @return 混合结果，含 HEX、色名、语义、解读文案
     */
    public MixResult mix(List<String> hexes, double[] weights) {
        if (hexes == null || hexes.isEmpty()) {
            throw new IllegalArgumentException("至少选择一个颜色");
        }
        if (hexes.size() > 4) {
            // FR-10 明确限制 4 色：超过后混合结果趋灰，失去辨识度。
            // 拦在这里而不是靠前端禁用，是因为接口可以被直接调用。
            throw new IllegalArgumentException("最多混合 4 种颜色");
        }

        List<LabColor> labs = hexes.stream().map(ColorSpace::hexToLab).toList();
        LabColor mixed = ColorSpace.mix(labs, weights);
        String mixedHex = ColorSpace.labToHex(mixed);

        // 象限判定取输入色的平均效价/唤醒度，而不是混合色反算——
        // 混合后的 Lab 无法直接映射回效价/唤醒度（那是心理量，不是色彩量），
        // 而输入色的象限是已知的，平均它们才是最贴合用户意图的做法。
        double avgValence = 0;
        double avgArousal = 0;
        for (String hex : hexes) {
            ColorName nearest = nearestOverall(ColorSpace.hexToLab(hex));
            avgValence += nearest.valence();
            avgArousal += nearest.arousal();
        }
        int valence = (int) Math.round(avgValence / hexes.size());
        int arousal = (int) Math.round(avgArousal / hexes.size());

        List<ColorName> candidates = ColorNameLibrary.inQuadrant(valence, arousal);
        if (candidates.isEmpty()) {
            // 象限内一个候选都没有属于数据缺陷，退回全局匹配并留日志，
            // 不能因此让用户连记录都存不下去
            log.warn("象限 valence={} arousal={} 无候选色名，退回全局匹配", valence, arousal);
            candidates = ColorNameLibrary.all();
        }

        ColorName best = candidates.get(0);
        double minDelta = Double.MAX_VALUE;
        for (ColorName c : candidates) {
            double d = ColorSpace.deltaE76(mixed, c.lab());
            if (d < minDelta) {
                minDelta = d;
                best = c;
            }
        }

        String interpretation = composeInterpretation(best);

        log.debug("色彩混合 hexes={} → {} 匹配「{}」ΔE={}",
                hexes, mixedHex, best.name(), String.format("%.2f", minDelta));

        return new MixResult(mixedHex, best.name(), best.meaning(), interpretation,
                valence, arousal, hexes, weights);
    }

    /**
     * 组装解读文案（FR-10 第 6 步）。
     *
     * <p>需求书的模板是「今日你的心情是{色名}」+ 情绪语义 + 一句状态评述。
     * 这里<b>主动拼出前半句</b>，而不是靠在模板字符串里写占位符：
     * 模板是逐条手写的，依赖每条都记得写 {name} 迟早会漏，
     * 漏了不报错、只是文案里没有色名，测试才能发现。把这一句交给代码保证，
     * 文案作者只需要关心后半句怎么说人话。
     */
    private String composeInterpretation(ColorName c) {
        return "今日你的心情是「" + c.name() + "」——" + c.template();
    }

    /** 全局最近的色名，用于给单个输入色定象限 */
    private ColorName nearestOverall(LabColor lab) {
        ColorName best = ColorNameLibrary.all().get(0);
        double minDelta = Double.MAX_VALUE;
        for (ColorName c : ColorNameLibrary.all()) {
            double d = ColorSpace.deltaE76(lab, c.lab());
            if (d < minDelta) {
                minDelta = d;
                best = c;
            }
        }
        return best;
    }

    /**
     * 混合结果。
     *
     * @param hex            混合后的颜色
     * @param name           匹配到的色名
     * @param meaning        情绪语义
     * @param interpretation 解读文案
     * @param valence        效价 1~5
     * @param arousal        唤醒度 1~5
     * @param ingredients    参与混合的原始色
     * @param weights        各自权重，可能为 null
     */
    public record MixResult(
            String hex,
            String name,
            String meaning,
            String interpretation,
            int valence,
            int arousal,
            List<String> ingredients,
            double[] weights) {
    }
}
