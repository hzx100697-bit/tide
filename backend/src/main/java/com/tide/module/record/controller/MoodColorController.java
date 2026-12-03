package com.tide.module.record.controller;

import com.tide.common.result.ApiResponse;
import com.tide.module.record.color.MoodColorService;
import com.tide.module.record.color.ColorName;
import com.tide.module.record.color.ColorNameLibrary;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 心情色彩接口（FR-10）。
 *
 * <p>为什么要有「预览」这个接口：用户在色盘上拖动时，需要立刻看到
 * 「这样混出来叫什么颜色」。如果只在保存后才返回结果，
 * 用户是在盲选——选完了才知道「原来这是墨色」，不符合 FR-10 的交互流程。
 *
 * <p>前端也有一份同算法的实现用于本地实时预览，两者并存不是冗余：
 * 前端那份负责拖动时的即时反馈（等一次网络往返会有明显延迟），
 * 这个接口负责「保存前确认」和「色名以服务端为准」——
 * 若只信前端，客户端算错就会把错色名写进库里。
 */
@RestController
@RequestMapping("/api/v1/mood-colors")
@RequiredArgsConstructor
public class MoodColorController {

    private final MoodColorService moodColorService;

    /**
     * 混合预览。
     *
     * @param body 色块与权重，格式与建记录时的 colors 字段一致
     */
    @PostMapping("/preview")
    public ApiResponse<MoodColorService.MixResult> preview(@RequestBody PreviewRequest body) {
        if (body == null || body.colors() == null || body.colors().isEmpty()) {
            return ApiResponse.ok(null);
        }
        List<String> hexes = body.colors().stream().map(Item::hex).toList();
        double[] weights = body.colors().stream()
                .mapToDouble(i -> i.weight() == null ? 1.0 : i.weight())
                .toArray();
        return ApiResponse.ok(moodColorService.mix(hexes, weights));
    }

    /**
     * 全部色名，按象限分组返回。
     *
     * <p>给「翻色名库」用——用户看完当天的自动匹配结果，
     * 可能会想「我觉得更像是苔绿」。这时让他自己挑，比只给一个结果更尊重他。
     * 这也是 FR-10 第 7 步「用户可自主命名」的一种低成本实现：
     * 先支持在库里挑，再支持完全自定义。
     */
    @GetMapping("/palette")
    public ApiResponse<List<ColorName>> palette(
            @RequestParam(required = false) Integer valence,
            @RequestParam(required = false) Integer arousal) {

        if (valence != null && arousal != null) {
            return ApiResponse.ok(ColorNameLibrary.inQuadrant(valence, arousal));
        }
        return ApiResponse.ok(ColorNameLibrary.all());
    }

    public record PreviewRequest(List<Item> colors) {
    }

    public record Item(String hex, Double weight) {
    }
}
