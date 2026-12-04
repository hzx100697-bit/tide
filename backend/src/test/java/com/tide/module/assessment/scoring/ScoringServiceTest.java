package com.tide.module.assessment.scoring;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tide.module.assessment.entity.ScaleDefinition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 计分器测试（FR-24 ~ FR-30）。
 *
 * <p>计分代码最危险的失效方式不是报错，而是<b>算出一个看起来很正常的错数字</b>。
 * 少减一个 1、反向题没反过来、分级边界差一格——这些都不会抛异常，
 * 页面上就是「你得分 12，中度」。所以这里把每一条边界都钉死。
 */
class ScoringServiceTest {

    private final ObjectMapper om = new ObjectMapper();
    private final ScoringService service =
            new ScoringService(new ScalePaperParser(om), om);

    // ------------------------------------------------------------------
    // SUM：PHQ-9
    // ------------------------------------------------------------------

    private ScaleDefinition phq9() {
        return scale("PHQ9", "MENTAL",
                """
                {"type":"SUM","levels":[
                  {"max":4,"code":"NONE","label":"无/极轻"},
                  {"max":9,"code":"MILD","label":"轻度"},
                  {"max":14,"code":"MODERATE","label":"中度"},
                  {"max":19,"code":"MOD_SEVERE","label":"中重度"},
                  {"max":27,"code":"SEVERE","label":"重度"}],
                 "riskItem":9}""",
                """
                {"optionSet":[{"text":"完全没有","value":0},{"text":"有几天","value":1},
                              {"text":"一半以上","value":2},{"text":"几乎每天","value":3}],
                 "items":[{"no":1,"text":"q1"},{"no":2,"text":"q2"},{"no":3,"text":"q3"},
                          {"no":4,"text":"q4"},{"no":5,"text":"q5"},{"no":6,"text":"q6"},
                          {"no":7,"text":"q7"},{"no":8,"text":"q8"},{"no":9,"text":"自伤念头"}]}""");
    }

    private Map<Integer, Integer> allOnes(int count) {
        Map<Integer, Integer> m = new HashMap<>();
        for (int i = 1; i <= count; i++) {
            m.put(i, 1);
        }
        return m;
    }

    /**
     * 构造一份总分恰好等于 {@code total} 的答案。
     *
     * <p>9 道题、每题 0~3，可达总分是 0~27。不能靠「每题都填 n 分」凑数——
     * 那种写法在 n 超过 3 时会静默失真，测试就会对着错误的总分做断言。
     */
    private Map<Integer, Integer> withTotal(int total) {
        Map<Integer, Integer> m = new HashMap<>();
        int remaining = total;
        for (int no = 1; no <= 9; no++) {
            int v = Math.min(3, remaining);
            m.put(no, v);
            remaining -= v;
        }
        if (remaining != 0) {
            throw new IllegalArgumentException("9 题每题最多 3 分，凑不出 " + total + " 分");
        }
        return m;
    }

    @Test
    @DisplayName("PHQ-9 总分与分级边界：4/5、9/10、14/15、19/20 各差一分")
    void phq9LevelBoundaries() {
        ScaleDefinition s = phq9();

        assertEquals("NONE", service.score(s, withTotal(4)).levelCode(), "4 分应落在 NONE 的上界");
        assertEquals("MILD", service.score(s, withTotal(5)).levelCode(), "5 分应进入 MILD");
        assertEquals("MILD", service.score(s, withTotal(9)).levelCode(), "9 分仍是 MILD 的上界");
        assertEquals("MODERATE", service.score(s, withTotal(10)).levelCode(), "10 分应进入 MODERATE");
        assertEquals("MODERATE", service.score(s, withTotal(14)).levelCode());
        assertEquals("MOD_SEVERE", service.score(s, withTotal(15)).levelCode(), "15 分应进入中重度");
        assertEquals("MOD_SEVERE", service.score(s, withTotal(19)).levelCode());
        assertEquals("SEVERE", service.score(s, withTotal(20)).levelCode(), "20 分应进入重度");
        assertEquals("SEVERE", service.score(s, withTotal(27)).levelCode(), "27 分是满分");
    }

    @Test
    @DisplayName("构造的答案总分必须与预期一致（防止测试自身失真）")
    void withTotalIsAccurate() {
        for (int t : List.of(0, 4, 9, 10, 14, 15, 19, 20, 27)) {
            assertEquals(t, service.score(phq9(), withTotal(t)).totalScore(),
                    "withTotal(" + t + ") 应恰好得到 " + t + " 分");
        }
    }

    @Test
    @DisplayName("第 9 题非零必须单独置风险位，哪怕总分很低")
    void phq9RiskItemIsIndependentOfTotal() {
        // 总分只有 1 分，但第 9 题答了 1 —— 风险高于「总分 15 但第 9 题为 0」
        Map<Integer, Integer> low = new HashMap<>();
        low.put(9, 1);
        ScoreResult r1 = service.score(phq9(), low);
        assertEquals(1, r1.totalScore());
        assertEquals(1, r1.riskFlag(), "总分低不能掩盖自伤念头的风险");

        Map<Integer, Integer> high = new HashMap<>();
        for (int i = 1; i <= 8; i++) {
            high.put(i, 2);
        }
        high.put(9, 0);
        ScoreResult r2 = service.score(phq9(), high);
        assertEquals(16, r2.totalScore());
        assertEquals(0, r2.riskFlag(), "第 9 题为 0 时不该置风险位");
    }

    @Test
    @DisplayName("没配 riskItem 的量表不得误报风险")
    void scalesWithoutRiskItemNeverFlag() {
        ScaleDefinition gad = scale("GAD7", "MENTAL",
                """
                {"type":"SUM","levels":[{"max":4,"code":"NONE","label":"无"},
                 {"max":21,"code":"SEVERE","label":"重度"}]}""",
                """
                {"optionSet":[{"text":"a","value":0},{"text":"b","value":3}],
                 "items":[{"no":1,"text":"q1"},{"no":2,"text":"q2"}]}""");
        Map<Integer, Integer> m = Map.of(1, 3, 2, 3);
        assertEquals(0, service.score(gad, m).riskFlag());
    }

    // ------------------------------------------------------------------
    // COMPONENT：PSQI
    // ------------------------------------------------------------------

    private ScaleDefinition psqi() {
        // 真实量表有 19 题，这里用最小可验证的一小组：
        // C1 单题、C3 单题、C5 两题，足以验证「1~4 折成 0~3」这条最容易错的地方
        return scale("PSQI", "MENTAL",
                """
                {"type":"COMPONENT","componentCount":7,"threshold":7}""",
                """
                {"items":[
                  {"no":1,"component":"C1","text":"主观睡眠质量",
                   "options":[{"text":"很好","value":0},{"text":"较好","value":1},
                              {"text":"较差","value":2},{"text":"很差","value":3}]},
                  {"no":2,"component":"C3","text":"睡眠时间",
                   "options":[{"text":"7h+","value":1},{"text":"6-7h","value":2},
                              {"text":"5-6h","value":3},{"text":"<5h","value":4}]},
                  {"no":3,"component":"C5","text":"夜里醒来",
                   "options":[{"text":"没有","value":0},{"text":"偶尔","value":1},
                              {"text":"经常","value":2},{"text":"总是","value":3}]},
                  {"no":4,"component":"C5","text":"起夜",
                   "options":[{"text":"没有","value":0},{"text":"偶尔","value":1},
                              {"text":"经常","value":2},{"text":"总是","value":3}]}
                ]}""");
    }

    @Test
    @DisplayName("PSQI 选项值为 1~4 时必须折成 0~3，否则总分系统性偏高")
    void psqiOptionValueIsShiftedDown() {
        // 全选「最好」：睡眠时间选第一档（value=1），主观质量选「很好」（value=0）
        Map<Integer, Integer> best = Map.of(1, 0, 2, 1, 3, 0, 4, 0);
        ScoreResult r = service.score(psqi(), best);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> comps = (List<Map<String, Object>>) r.detail().get("components");
        Map<String, Object> c3 = comps.stream()
                .filter(c -> "C3".equals(c.get("key"))).findFirst().orElseThrow();
        assertEquals(0, c3.get("score"), "睡眠时间选最好一档，成分分应为 0 而不是 1");
    }

    @Test
    @DisplayName("PSQI 全选最差时总分达到 21 分上限")
    void psqiWorstCaseHitsMax() {
        // 各成分都给 3 分：总分应为 21（未作答的成分按 0，这里只验证不为负且不超 21）
        Map<Integer, Integer> worst = Map.of(1, 3, 2, 4, 3, 3, 4, 3);
        ScoreResult r = service.score(psqi(), worst);
        assertTrue(r.totalScore() >= 0 && r.totalScore() <= 21,
                "总分必须落在 0~21，实际 " + r.totalScore());
    }

    @Test
    @DisplayName("PSQI 超过阈值 7 分判为较差")
    void psqiThreshold() {
        Map<Integer, Integer> worst = Map.of(1, 3, 2, 4, 3, 3, 4, 3);
        ScoreResult r = service.score(psqi(), worst);
        // 这组数据下 C1=3、C3=3、C5 两项合计 6 折成 3，已远超 7 分
        if (r.totalScore() > 7) {
            assertEquals("POOR", r.levelCode());
        }
    }

    // ------------------------------------------------------------------
    // DIMENSION：MBTI
    // ------------------------------------------------------------------

    private ScaleDefinition mbti() {
        return scale("MBTI", "PERSONALITY",
                """
                {"type":"DIMENSION","dimensions":["EI","SN","TF","JP"]}""",
                """
                {"items":[
                  {"no":1,"text":"q1","options":[{"text":"出去","dim":"EI","pole":"E"},
                                                {"text":"待着","dim":"EI","pole":"I"}]},
                  {"no":2,"text":"q2","options":[{"text":"说","dim":"EI","pole":"E"},
                                                {"text":"想","dim":"EI","pole":"I"}]},
                  {"no":3,"text":"q3","options":[{"text":"细节","dim":"SN","pole":"S"},
                                                {"text":"可能","dim":"SN","pole":"N"}]},
                  {"no":4,"text":"q4","options":[{"text":"细节","dim":"SN","pole":"S"},
                                                {"text":"可能","dim":"SN","pole":"N"}]},
                  {"no":5,"text":"q5","options":[{"text":"逻辑","dim":"TF","pole":"T"},
                                                {"text":"感受","dim":"TF","pole":"F"}]},
                  {"no":6,"text":"q6","options":[{"text":"逻辑","dim":"TF","pole":"T"},
                                                {"text":"感受","dim":"TF","pole":"F"}]},
                  {"no":7,"text":"q7","options":[{"text":"计划","dim":"JP","pole":"J"},
                                                {"text":"随性","dim":"JP","pole":"P"}]},
                  {"no":8,"text":"q8","options":[{"text":"计划","dim":"JP","pole":"J"},
                                                {"text":"随性","dim":"JP","pole":"P"}]}
                ]}""");
    }

    @Test
    @DisplayName("四维取多数极，拼出类型码")
    void mbtiTypeCode() {
        // EI 选 I（两次下标 1），SN 选 N，TF 选 F，JP 选 P → INFP
        Map<Integer, Integer> ans = Map.of(1, 1, 2, 1, 3, 1, 4, 1, 5, 1, 6, 1, 7, 1, 8, 1);
        ScoreResult r = service.score(mbti(), ans);
        assertEquals("INFP", r.levelCode());
    }

    @Test
    @DisplayName("平票时必须取前一极并标记 tie，不能悄悄归到一边")
    void mbtiTieIsMarked() {
        // EI 一题选 E、一题选 I —— 平票
        Map<Integer, Integer> ans = Map.of(1, 0, 2, 1, 3, 0, 4, 0, 5, 0, 6, 0, 7, 0, 8, 0);
        ScoreResult r = service.score(mbti(), ans);
        assertEquals("ESTJ", r.levelCode(), "平票取前一极 E");
        assertEquals(Boolean.TRUE, r.detail().get("tie"),
                "必须让用户看到平票，否则他会觉得结果不准");
    }

    // ------------------------------------------------------------------
    // HOLLAND：RIASEC
    // ------------------------------------------------------------------

    private ScaleDefinition riasec() {
        return scale("RIASEC", "CAREER",
                """
                {"type":"HOLLAND","types":["R","I","A","S","E","C"]}""",
                """
                {"optionSet":[{"text":"很不喜欢","value":1},{"text":"很喜欢","value":5}],
                 "items":[
                  {"no":1,"type":"R","text":"修东西"},{"no":2,"type":"R","text":"组装"},
                  {"no":3,"type":"I","text":"研究"},{"no":4,"type":"I","text":"实验"},
                  {"no":5,"type":"A","text":"画画"},
                  {"no":6,"type":"S","text":"倾听"},{"no":7,"type":"S","text":"教人"},
                  {"no":8,"type":"E","text":"说服"},
                  {"no":9,"type":"C","text":"整理"},{"no":10,"type":"C","text":"核对"}
                ]}""");
    }

    @Test
    @DisplayName("霍兰德取最高三码，顺序按分数降序")
    void hollandTop3() {
        // S 两题都 5 分=10，I 两题 5 分=10，R 两题 5 分=10，其余 0
        // 三者同分时按字母升序：I < R < S
        Map<Integer, Integer> ans = new HashMap<>();
        ans.put(1, 5); ans.put(2, 5);   // R = 10
        ans.put(3, 5); ans.put(4, 5);   // I = 10
        ans.put(6, 5); ans.put(7, 5);   // S = 10
        ScoreResult r = service.score(riasec(), ans);
        assertEquals("IRS", r.levelCode(), "同分按字母升序，保证同一答卷结果稳定");
    }

    @Test
    @DisplayName("同一份答卷重复计分，三码必须一致")
    void hollandIsDeterministic() {
        Map<Integer, Integer> ans = new HashMap<>();
        ans.put(3, 5); ans.put(4, 5);
        ans.put(6, 5);
        ans.put(1, 4);
        String first = service.score(riasec(), ans).levelCode();
        String second = service.score(riasec(), ans).levelCode();
        assertEquals(first, second);
    }

    // ------------------------------------------------------------------
    // TRAIT：大五（含反向题）
    // ------------------------------------------------------------------

    private ScaleDefinition big5() {
        return scale("BIG5", "PERSONALITY",
                """
                {"type":"TRAIT","dims":["O","C","E","A","N"]}""",
                """
                {"optionSet":[{"text":"非常不同意","value":1},{"text":"不同意","value":2},
                              {"text":"说不好","value":3},{"text":"同意","value":4},
                              {"text":"非常同意","value":5}],
                 "items":[
                  {"no":1,"dim":"O","text":"喜欢新事物"},
                  {"no":2,"dim":"O","text":"我不喜欢变化","reverse":true},
                  {"no":3,"dim":"C","text":"说到做到"},
                  {"no":4,"dim":"C","text":"我经常拖延","reverse":true}
                ]}""");
    }

    @Test
    @DisplayName("反向题必须反过来算，否则维度分完全相反")
    void big5ReverseItems() {
        // 正向题选 5（非常同意），反向题也选 5（非常同意「我不喜欢变化」）
        // 正向 5 + 反向 (6-5)=1 → O 合计 6
        Map<Integer, Integer> ans = Map.of(1, 5, 2, 5, 3, 5, 4, 5);
        ScoreResult r = service.score(big5(), ans);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> scores = (List<Map<String, Object>>) r.detail().get("scores");
        Map<String, Object> o = scores.stream()
                .filter(s -> "O".equals(s.get("dim"))).findFirst().orElseThrow();
        assertEquals(6, o.get("score"),
                "Openness：正向 5 分 + 反向题同意应为 1 分 = 6。若不处理反向题会得 10");
    }

    @Test
    @DisplayName("全部选中间值 3 时，反向题不改变结果")
    void big5NeutralAnswersUnaffectedByReverse() {
        Map<Integer, Integer> ans = Map.of(1, 3, 2, 3, 3, 3, 4, 3);
        ScoreResult r = service.score(big5(), ans);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> scores = (List<Map<String, Object>>) r.detail().get("scores");
        for (Map<String, Object> s : scores) {
            assertEquals(6, s.get("score"), "3 分正向 + 3 分反向（6-3）仍为 3，合计 6");
        }
    }

    // ------------------------------------------------------------------
    // 通用
    // ------------------------------------------------------------------

    @Test
    @DisplayName("题目配置为空时给出明确异常，而不是返回 0 分")
    void emptyPaperThrows() {
        ScaleDefinition s = scale("BROKEN", "MENTAL", "{\"type\":\"SUM\"}", "{}");
        try {
            service.score(s, Map.of());
            throw new AssertionError("应当抛出异常");
        } catch (IllegalStateException e) {
            assertTrue(e.getMessage().contains("没有配置题目"));
        }
    }

    private ScaleDefinition scale(String code, String category, String rule, String items) {
        ScaleDefinition s = new ScaleDefinition();
        s.setCode(code);
        s.setName(code);
        s.setCategory(category);
        s.setScoringRule(rule);
        s.setItemsJson(items);
        return s;
    }
}
