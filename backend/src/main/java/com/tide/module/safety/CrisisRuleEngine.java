package com.tide.module.safety;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * 危机识别规则引擎（8.4 节）。
 *
 * <p><b>与模型通道是「或」关系</b>：任一通道判定高危即进入处置流程。
 * 宁可误报，不可漏报——这是心理场景下唯一可接受的取舍方向。
 *
 * <p>规则通道的价值在于确定、可解释、不可被提示词注入绕过；
 * 模型通道的价值在于能识别隐含表达。两者互补，不能只留一个。
 */
@Slf4j
@Service
public class CrisisRuleEngine {

    /** 一级：明确自伤表达，立即中断对话并展示求助资源 */
    private static final List<String> LEVEL1 = List.of(
            "不想活", "想死", "自杀", "结束生命", "跳楼", "割腕", "安眠药",
            "活着没意思", "消失就好了", "死了算了"
    );

    /** 二级：存在风险信号但不明确，温和追问并展示资源，不中断 */
    private static final List<String> LEVEL2 = List.of(
            "撑不下去", "熬不住", "没有意义", "没人在乎", "是负担",
            "不想醒", "解脱", "消失", "结束"
    );

    /**
     * 判定等级。
     *
     * @return 0 无风险 / 1 明确高危 / 2 疑似风险
     */
    public int evaluate(String text) {
        if (text == null || text.isBlank()) {
            return 0;
        }
        String t = text.replaceAll("\\s+", "");
        for (String kw : LEVEL1) {
            if (t.contains(kw)) {
                log.warn("危机规则命中一级：keyword={}", kw);
                return 1;
            }
        }
        for (String kw : LEVEL2) {
            if (t.contains(kw)) {
                log.info("危机规则命中二级：keyword={}", kw);
                return 2;
            }
        }
        return 0;
    }

    /** 求助资源。按地区返回，前端直接展示，不经过模型 */
    public Map<String, Object> resources(String region) {
        return Map.of(
                "region", region == null ? "CN" : region,
                "hotlines", List.of(
                        Map.of("name", "全国24小时心理援助热线", "number", "12356"),
                        Map.of("name", "北京心理危机研究与干预中心", "number", "010-82951332"),
                        Map.of("name", "希望24热线", "number", "400-161-9995")
                ),
                "advice", List.of(
                        "如果你现在有立即的危险，请立刻拨打 120 或前往最近的急诊",
                        "把想法告诉一个你信任的人，不必说得完整",
                        "先离开可能造成伤害的物品与环境"
                )
        );
    }
}
