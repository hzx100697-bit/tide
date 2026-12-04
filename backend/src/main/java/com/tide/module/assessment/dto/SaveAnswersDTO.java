package com.tide.module.assessment.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.Map;

/**
 * 保存作答（FR-26「进度可保存」、A.5「支持中断续答」）。
 *
 * <p><b>形状是「题号 → 选项下标」的映射</b>，不是数组。理由：
 * <ol>
 *   <li>前端手里本来就是一份 map（回填、续答、跳题都按题号取），
 *       改成数组要来回转换，转错一次就是「答了第 3 题，存到第 4 题」；</li>
 *   <li>整份重发靠 {@code (assessment_id, item_no)} 唯一键做 UPSERT，
 *       天然幂等——同一份答案发两遍，库里还是一样；</li>
 *   <li>按题号取用，缺题就是没答，不需要额外约定「空位用什么值表示」。</li>
 * </ol>
 *
 * <p>注意 JSON 的键只能是字符串，Jackson 会转成 {@code Integer}；
 * 若键写成 {@code "第1题"} 这种非法数字，请求会在反序列化阶段被拒（400）。
 */
@Data
public class SaveAnswersDTO {

    @NotNull(message = "缺少作答内容")
    @Size(max = 100, message = "题目数量超出上限")
    private Map<Integer, Integer> answers;
}
