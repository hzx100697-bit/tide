package com.tide.module.record.controller;

import com.tide.common.result.ApiResponse;
import com.tide.module.record.service.EmotionDictService;
import com.tide.module.record.vo.EmotionCategoryVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 情绪字典接口（FR-09 维度①②）。
 *
 * <p>这是纯公共数据，不含任何用户信息，理论上可以匿名开放。
 * 但它只在「已登录后进录入页」时才用得到，匿名开放并不会带来任何体验收益，
 * 反而多一个需要考虑限流的入口。因此仍要求登录——
 * <b>能不开放的就不开放</b>，这比事后逐个排查哪些接口漏了鉴权更省心。
 */
@RestController
@RequestMapping("/api/v1/emotions")
@RequiredArgsConstructor
public class EmotionDictController {

    private final EmotionDictService emotionDictService;

    @GetMapping("/tree")
    public ApiResponse<List<EmotionCategoryVO>> tree() {
        return ApiResponse.ok(emotionDictService.tree());
    }
}
