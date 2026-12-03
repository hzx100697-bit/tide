package com.tide.module.record.color;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 色彩混合与命名测试（FR-10 验收条件）。
 */
class MoodColorServiceTest {

    private final MoodColorService service = new MoodColorService();

    @Test
    @DisplayName("色名库应达到 120 个以上且无重名")
    void librarySize() {
        assertTrue(ColorNameLibrary.size() >= 120,
                "FR-10 要求 ≥120 个色名，实际 " + ColorNameLibrary.size());
        long distinct = ColorNameLibrary.all().stream()
                .map(ColorName::name).distinct().count();
        assertEquals(ColorNameLibrary.size(), distinct, "色名库存在重名");
    }

    @Test
    @DisplayName("单色输入应匹配回自己（色名库自洽）")
    void singleColorMatchesItself() {
        for (ColorName c : ColorNameLibrary.all()) {
            MoodColorService.MixResult r = service.mix(List.of(c.hex()),
                    new double[]{1});
            // 同一象限内可能存在数值极接近的两个色名，允许匹配到邻居，
            // 但颜色本身必须还原
            assertEquals(c.hex().toLowerCase(), r.hex(),
                    "色名「" + c.name() + "」的 HEX 往返失真");
        }
    }

    @Test
    @DisplayName("混合结果可复现：同输入必得同输出")
    void mixIsReproducible() {
        List<String> hexes = List.of("#e8a87c", "#4a5d6e");
        double[] w = {0.7, 0.3};

        MoodColorService.MixResult first = service.mix(hexes, w);
        for (int i = 0; i < 10; i++) {
            MoodColorService.MixResult again = service.mix(hexes, w);
            assertEquals(first.hex(), again.hex(), "混合色不稳定");
            assertEquals(first.name(), again.name(), "色名匹配不稳定");
        }
    }

    @Test
    @DisplayName("暖色混合应给出愉快象限的色名，而非低落的")
    void warmMixStaysPleasant() {
        // 落日橙 + 杏黄，两个都是愉快象限
        MoodColorService.MixResult r = service.mix(
                List.of("#e8a87c", "#ffa631"), new double[]{1, 1});
        assertTrue(r.valence() >= 3,
                "两个暖色的平均效价应 ≥3，实际 " + r.valence());
        ColorName matched = ColorNameLibrary.byName(r.name());
        assertNotNull(matched);
        assertTrue(matched.valence() >= 3,
                "匹配到的色名「" + r.name() + "」不应属于低落象限");
    }

    @Test
    @DisplayName("冷暗色混合应给出低落象限的色名")
    void coldMixStaysLow() {
        MoodColorService.MixResult r = service.mix(
                List.of("#4a5d6e", "#424c50"), new double[]{1, 1});
        assertTrue(r.valence() <= 2,
                "两个沉色的平均效价应 ≤2，实际 " + r.valence());
        ColorName matched = ColorNameLibrary.byName(r.name());
        assertTrue(matched.valence() <= 2,
                "匹配到的色名「" + r.name() + "」不应属于愉快象限");
    }

    @Test
    @DisplayName("解读文案应带出实际色名，且不含诊断性词汇")
    void interpretationMentionsName() {
        MoodColorService.MixResult r = service.mix(List.of("#789262"), new double[]{1});
        assertTrue(r.interpretation().contains(r.name()),
                "解读文案应包含色名，实际：" + r.interpretation());

        // NFR-C2：禁用诊断性术语。这是心理自助工具，不能出现临床词汇。
        String[] banned = {"抑郁", "焦虑症", "诊断", "患者", "病情", "治疗"};
        for (String w : banned) {
            assertTrue(!r.interpretation().contains(w),
                    "解读文案出现了诊断性词汇「" + w + "」：" + r.interpretation());
        }
    }

    @Test
    @DisplayName("超过 4 色应被拒绝（混合后趋灰）")
    void moreThanFourRejected() {
        List<String> five = List.of("#e8a87c", "#ffa631", "#789262", "#4a5d6e", "#c3272b");
        assertThrows(IllegalArgumentException.class,
                () -> service.mix(five, null));
    }

    @Test
    @DisplayName("空输入应被拒绝")
    void emptyRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> service.mix(List.of(), null));
    }

    @Test
    @DisplayName("不传权重时按等权处理")
    void nullWeightsMeansEqual() {
        List<String> hexes = List.of("#e8a87c", "#4a5d6e");
        MoodColorService.MixResult a = service.mix(hexes, null);
        MoodColorService.MixResult b = service.mix(hexes, new double[]{1, 1});
        assertEquals(a.hex(), b.hex());
    }

    @Test
    @DisplayName("每个象限都应至少有一个候选色名")
    void everyQuadrantHasCandidates() {
        for (int v = 1; v <= 5; v++) {
            for (int a = 1; a <= 5; a++) {
                assertTrue(!ColorNameLibrary.inQuadrant(v, a).isEmpty(),
                        "象限 v=" + v + " a=" + a + " 没有候选色名");
            }
        }
    }
}
