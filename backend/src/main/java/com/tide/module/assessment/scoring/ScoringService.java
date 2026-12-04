package com.tide.module.assessment.scoring;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tide.module.assessment.entity.ScaleDefinition;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 计分器（FR-24 ~ FR-30）。
 *
 * <p><b>五种计分类型，各自解决不同问题</b>：
 * <table border="1">
 *   <tr><th>type</th><th>用于</th><th>怎么算</th></tr>
 *   <tr><td>SUM</td><td>PHQ-9、GAD-7</td><td>每题分值累加，按 levels 分级</td></tr>
 *   <tr><td>COMPONENT</td><td>PSQI</td><td>19 题聚成 7 个成分，每成分 0~3，总分 0~21</td></tr>
 *   <tr><td>DIMENSION</td><td>MBTI</td><td>四维各数两极被选的次数，取多的一极</td></tr>
 *   <tr><td>HOLLAND</td><td>RIASEC</td><td>六型各自累加，取最高三码</td></tr>
 *   <tr><td>TRAIT</td><td>大五、职业锚</td><td>各维度累加（含反向题），按分排序</td></tr>
 * </table>
 *
 * <p><b>为什么不用一个「通用权重矩阵」统一算</b>：
 * 这五种计分的语义根本不同——SUM 的分数可以跨人比较，
 * MBTI 的「分数」没有意义（只有类型有意义），RIASEC 只关心排序。
 * 硬凑成一个模型，会让每种量表的特殊之处都得靠 if 补回来。
 *
 * <p><b>这里不做任何诊断性判断</b>：只给分值和分级标签。
 * 「什么意思、该怎么办」由结果页按 FR-31 的要求用中性语言解释。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScoringService {

    private final ScalePaperParser parser;
    private final ObjectMapper objectMapper;

    /**
     * 计分。
     *
     * @param scale   量表定义（含题目与计分规则）
     * @param answers 题号 → 作答值
     */
    public ScoreResult score(ScaleDefinition scale, Map<Integer, Integer> answers) {
        ScalePaperParser.ScalePaper paper = parser.parse(scale.getItemsJson());
        if (paper.isEmpty()) {
            throw new IllegalStateException("量表「" + scale.getName() + "」没有配置题目");
        }

        JsonNode rule = readRule(scale.getScoringRule());
        String type = rule == null ? "SUM" : rule.path("type").asText("SUM");

        return switch (type) {
            case "COMPONENT" -> scoreComponent(paper, answers, rule);
            case "DIMENSION" -> scoreDimension(paper, answers, rule);
            case "HOLLAND" -> scoreHolland(paper, answers);
            case "TRAIT" -> scoreTrait(paper, answers);
            default -> scoreSum(paper, answers, rule);
        };
    }

    // ------------------------------------------------------------------
    // SUM：PHQ-9 / GAD-7
    // ------------------------------------------------------------------

    /**
     * 累加计分。
     *
     * <p>风险项单独处理：PHQ-9 第 9 题（自伤念头）任何非零作答都要置 riskFlag，
     * 且<b>不能并进总分</b>。理由见 {@code AssessmentResult.riskFlag} 的注释——
     * 总分 8 分但第 9 题答 2 分，风险高于总分 15 分但第 9 题为 0。
     */
    private ScoreResult scoreSum(ScalePaperParser.ScalePaper paper,
                                 Map<Integer, Integer> answers, JsonNode rule) {
        int total = 0;
        int max = 0;
        for (ScalePaperParser.Item item : paper.items()) {
            Integer v = answers.get(item.no());
            if (v != null) {
                total += v;
            }
            // 单题最高分取选项最大值，用来算满分，不写死
            max += item.options().stream()
                    .mapToInt(o -> o.value() == null ? 0 : o.value())
                    .max().orElse(0);
        }

        // 风险项：配置里写 riskItem 才判。没配的量表不该被误判
        int riskFlag = 0;
        int riskItem = rule.path("riskItem").asInt(0);
        if (riskItem > 0) {
            Integer rv = answers.get(riskItem);
            riskFlag = (rv != null && rv > 0) ? 1 : 0;
        }

        String[] level = resolveLevel(rule, total);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("type", "SUM");
        detail.put("total", total);
        detail.put("max", max);
        detail.put("levels", levelsForChart(rule));
        detail.put("answered", answers.size());

        return new ScoreResult(total, level[0], level[1], detail, riskFlag);
    }

    /**
     * 按 levels 找分级。
     *
     * <p>levels 的语义是「上界」：{@code {"max":4}} 表示 0~4 属于这一档。
     * 从低到高扫，第一个 total <= max 的即为结果。
     * 都不匹配时取最后一档——总分超过配置最大值时不至于返回空分级。
     */
    private String[] resolveLevel(JsonNode rule, int total) {
        JsonNode levels = rule.get("levels");
        if (levels == null || !levels.isArray() || levels.isEmpty()) {
            return new String[]{"UNKNOWN", "未分级"};
        }
        JsonNode last = levels.get(levels.size() - 1);
        for (JsonNode lv : levels) {
            if (total <= lv.path("max").asInt(Integer.MAX_VALUE)) {
                return new String[]{lv.path("code").asText("UNKNOWN"),
                        lv.path("label").asText("未分级")};
            }
        }
        return new String[]{last.path("code").asText("UNKNOWN"),
                last.path("label").asText("未分级")};
    }

    /** 分级表转成图表数据，供结果页画色带 */
    private List<Map<String, Object>> levelsForChart(JsonNode rule) {
        List<Map<String, Object>> list = new ArrayList<>();
        JsonNode levels = rule.get("levels");
        if (levels == null || !levels.isArray()) {
            return list;
        }
        int lower = 0;
        for (JsonNode lv : levels) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("code", lv.path("code").asText());
            m.put("label", lv.path("label").asText());
            m.put("min", lower);
            m.put("max", lv.path("max").asInt());
            list.add(m);
            // 下一档的下界 = 本档上界 + 1
            lower = lv.path("max").asInt() + 1;
        }
        return list;
    }

    // ------------------------------------------------------------------
    // COMPONENT：PSQI
    // ------------------------------------------------------------------

    /**
     * 成分计分（PSQI）。
     *
     * <p><b>这里有一处必须说明的近似</b>：标准 PSQI 的 C4（睡眠效率）
     * 要用精确的上床、起床、实际睡眠时长算出「实际睡眠 ÷ 卧床时长」。
     * 本实现的 4 个时间项是区间选择（因为 answer_value 是整数列，存不下 23:40），
     * 所以 C4 用区间中位值估算：
     * <pre>
     *   上床 21 前→20.5 时，21~23→22，23~1→24，1 后→26（按 24 小时制折回）
     *   起床 5 前→4.5，5~7→6，7~9→8，9 后→10
     *   卧床时长 = 起床 − 上床（跨零点按 +24 处理）
     * </pre>
     * 估算误差在半小时量级，对「分成 0~3 四档」的判断影响有限，
     * 但确实不如精确值。需要精确睡眠效率时走 FR-15 睡眠日志，那边有真实时间字段。
     */
    private ScoreResult scoreComponent(ScalePaperParser.ScalePaper paper,
                                       Map<Integer, Integer> answers, JsonNode rule) {
        Map<String, Integer> comp = new LinkedHashMap<>();
        for (String c : List.of("C1", "C2", "C3", "C4", "C5", "C6", "C7")) {
            comp.put(c, 0);
        }

        // 逐成分收集原始作答，再按 PSQI 的规则折算成 0~3
        Map<String, List<Integer>> raw = new LinkedHashMap<>();
        for (ScalePaperParser.Item item : paper.items()) {
            String c = item.component();
            if (c == null) {
                continue;
            }
            Integer v = answers.get(item.no());
            raw.computeIfAbsent(c, k -> new ArrayList<>());
            if (v != null) {
                raw.get(c).add(v);
            }
            // 未作答按 0 计，但下面只用已答数量判断成分是否成立
        }

        comp.put("C1", singleBucket(raw.get("C1")));
        comp.put("C3", singleBucket(raw.get("C3")));
        comp.put("C6", singleBucket(raw.get("C6")));

        // C2：入睡耗时档（1~4）+ 入睡困扰（0~3），合成 0~6 再折四档
        List<Integer> c2 = raw.getOrDefault("C2", List.of());
        int c2raw = 0;
        if (c2.size() >= 2) {
            c2raw = Math.max(0, c2.get(0) - 1) + c2.get(1);
        } else if (c2.size() == 1) {
            c2raw = Math.max(0, c2.get(0) - 1);
        }
        comp.put("C2", bucketSum(c2raw));

        // C5：14 项睡眠干扰累加，按 PSQI 的 0/1-9/10-18/19+ 分段
        int c5sum = raw.getOrDefault("C5", List.of()).stream().mapToInt(Integer::intValue).sum();
        comp.put("C5", c5sum == 0 ? 0 : c5sum <= 9 ? 1 : c5sum <= 18 ? 2 : 3);

        // C7：日间困倦 + 精力不足
        int c7sum = raw.getOrDefault("C7", List.of()).stream().mapToInt(Integer::intValue).sum();
        comp.put("C7", bucketSum(c7sum));

        // C4：用区间中位值估算睡眠效率
        comp.put("C4", efficiencyBucket(raw));

        int total = comp.values().stream().mapToInt(Integer::intValue).sum();

        // 分级：PSQI 以 7 分为界，>7 提示睡眠质量差
        int threshold = rule.path("threshold").asInt(7);
        String code = total > threshold ? "POOR" : "GOOD";
        String label = total > threshold ? "睡眠质量较差" : "睡眠质量尚可";

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("type", "COMPONENT");
        detail.put("total", total);
        detail.put("max", 21);
        detail.put("threshold", threshold);
        detail.put("components", componentDetail(comp));
        return new ScoreResult(total, code, label, detail, 0);
    }

    /**
     * 单题档位折算：把 1~4 的选项值映射到 0~3。
     *
     * <p>PSQI 的原始题目用 1~4 表示「很好→很差」，
     * 但成分分要求 0~3。直接用 1~4 会让总分系统性高 7 分，
     * 把「睡眠尚可」的人全部推进「睡眠差」。
     */
    private int singleBucket(List<Integer> values) {
        if (values == null || values.isEmpty()) {
            return 0;
        }
        return Math.max(0, Math.min(3, values.get(0) - 1));
    }

    /** 0~6 的合成值折成 0~3：0→0，1~2→1，3~4→2，5~6→3 */
    private int bucketSum(int sum) {
        if (sum <= 0) {
            return 0;
        }
        if (sum <= 2) {
            return 1;
        }
        return sum <= 4 ? 2 : 3;
    }

    /**
     * 睡眠效率档（C4）。
     *
     * <p>效率 = 实际睡眠时长 ÷ 卧床时长。卧床时长由上床/起床两个区间估算。
     * 估算出的卧床时长不合理（<=0 或 >16 小时）时返回 0，
     * 而不是算出一个负数效率——那种数据说明用户填错了，不该编一个分数出来。
     */
    private int efficiencyBucket(Map<String, List<Integer>> raw) {
        List<Integer> bed = raw.get("C4");
        // C4 的三项：上床、起床、实际睡眠时长
        if (bed == null || bed.size() < 3) {
            return 0;
        }
        double bedHour = switch (bed.get(0)) {
            case 1 -> 20.5;
            case 2 -> 22.0;
            case 3 -> 24.0;
            default -> 26.0;
        };
        double wakeHour = switch (bed.get(1)) {
            case 1 -> 4.5;
            case 2 -> 6.0;
            case 3 -> 8.0;
            default -> 10.0;
        };
        double sleepHours = switch (bed.get(2)) {
            case 1 -> 7.5;
            case 2 -> 6.5;
            case 3 -> 5.5;
            default -> 4.5;
        };
        double inBed = wakeHour - bedHour;
        if (inBed <= 0) {
            inBed += 24;
        }
        if (inBed <= 0 || inBed > 16) {
            return 0;
        }
        double eff = sleepHours / inBed * 100;
        if (eff >= 85) {
            return 0;
        }
        if (eff >= 75) {
            return 1;
        }
        return eff >= 65 ? 2 : 3;
    }

    /** 成分明细带中文名，前端直接渲染，不必自己维护一份 C1~C7 的翻译 */
    private List<Map<String, Object>> componentDetail(Map<String, Integer> comp) {
        Map<String, String> names = new LinkedHashMap<>();
        names.put("C1", "主观睡眠质量");
        names.put("C2", "入睡时间");
        names.put("C3", "睡眠时间");
        names.put("C4", "睡眠效率");
        names.put("C5", "睡眠障碍");
        names.put("C6", "催眠药物");
        names.put("C7", "日间功能");

        List<Map<String, Object>> list = new ArrayList<>();
        for (Map.Entry<String, Integer> e : comp.entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", e.getKey());
            m.put("name", names.getOrDefault(e.getKey(), e.getKey()));
            m.put("score", e.getValue());
            m.put("max", 3);
            list.add(m);
        }
        return list;
    }

    // ------------------------------------------------------------------
    // DIMENSION：MBTI
    // ------------------------------------------------------------------

    /**
     * 维度计分（MBTI）。
     *
     * <p>每维数两极各被选了几次，取得票多的一极。四维按 EI→SN→TF→JP 顺序拼成类型码。
     *
     * <p><b>平票怎么办</b>：取前一极（E/S/T/J），并在 detail 里标 {@code tie=true}。
     * 这一点必须让用户看见——「你的 T 和 F 各 3.5 票」和「你明显偏 T」是两件事，
     * 把平票悄悄归到一边，用户会觉得结果不准。
     */
    private ScoreResult scoreDimension(ScalePaperParser.ScalePaper paper,
                                       Map<Integer, Integer> answers, JsonNode rule) {
        // 维度顺序从配置读，读不到用 MBTI 的标准顺序
        List<String> dims = new ArrayList<>();
        JsonNode dn = rule.get("dimensions");
        if (dn != null && dn.isArray()) {
            // 用索引循环而不是 forEach：lambda 捕获的局部变量必须 effectively final，
            // 而 dims 在后面还有一次兜底赋值
            for (int i = 0; i < dn.size(); i++) {
                dims.add(dn.get(i).asText());
            }
        }
        if (dims.isEmpty()) {
            dims = List.of("EI", "SN", "TF", "JP");
        }

        // 每维每极的计数
        Map<String, Map<String, Integer>> counts = new LinkedHashMap<>();
        for (String d : dims) {
            counts.put(d, new LinkedHashMap<>());
        }

        for (ScalePaperParser.Item item : paper.items()) {
            Integer choice = answers.get(item.no());
            if (choice == null || choice < 0 || choice >= item.options().size()) {
                continue;
            }
            ScalePaperParser.Option opt = item.options().get(choice);
            if (opt.dim() == null || opt.pole() == null) {
                continue;
            }
            counts.computeIfAbsent(opt.dim(), k -> new LinkedHashMap<>())
                    .merge(opt.pole(), 1, Integer::sum);
        }

        StringBuilder type = new StringBuilder();
        List<Map<String, Object>> bars = new ArrayList<>();
        boolean tie = false;

        for (String d : dims) {
            Map<String, Integer> c = counts.getOrDefault(d, Map.of());
            if (c.isEmpty()) {
                type.append(d.charAt(0));
                continue;
            }
            // 保持选项出现顺序决定的前后极，平票时取前者
            String first = c.keySet().iterator().next();
            String best = first;
            for (Map.Entry<String, Integer> e : c.entrySet()) {
                if (e.getValue() > c.get(best)) {
                    best = e.getKey();
                }
            }
            int total = c.values().stream().mapToInt(Integer::intValue).sum();
            int bestCount = c.get(best);
            // 两个极各有总票数的一半，即平票
            boolean thisTie = total > 0 && bestCount * 2 == total && c.size() > 1;
            if (thisTie && !best.equals(first)) {
                // 平票且当前最优不是第一极时，回到第一极，保证「平票取前者」一致
                best = first;
            }
            tie |= thisTie;
            type.append(best);

            Map<String, Object> bar = new LinkedHashMap<>();
            bar.put("dim", d);
            bar.put("chosen", best);
            bar.put("tie", thisTie);
            List<Map<String, Object>> poles = new ArrayList<>();
            for (Map.Entry<String, Integer> e : c.entrySet()) {
                Map<String, Object> p = new LinkedHashMap<>();
                p.put("pole", e.getKey());
                p.put("count", e.getValue());
                p.put("percent", total == 0 ? 0 : Math.round(e.getValue() * 100f / total));
                poles.add(p);
            }
            bar.put("poles", poles);
            bars.add(bar);
        }

        String typeCode = type.toString();

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("type", "DIMENSION");
        detail.put("code", typeCode);
        detail.put("tie", tie);
        detail.put("bars", bars);
        detail.put("answered", answers.size());

        // MBTI 没有「总分」概念，total_score 存主导极的累计票数，仅作占位与趋势用
        int totalCount = counts.values().stream()
                .flatMap(m -> m.values().stream()).mapToInt(Integer::intValue).sum();

        String label = typeCode + (tie ? "（部分维度平票）" : "");
        return new ScoreResult(totalCount, typeCode, label, detail, 0);
    }

    // ------------------------------------------------------------------
    // HOLLAND：RIASEC
    // ------------------------------------------------------------------

    /**
     * 霍兰德计分。
     *
     * <p>六型各自累加，取最高三码组成 Holland Code（如 SEC）。
     * 同分时的排序必须稳定，否则同一份答卷两次提交给出不同的三码。
     * 这里按「分数降序 + 类型字母升序」排，结果是确定的。
     */
    private ScoreResult scoreHolland(ScalePaperParser.ScalePaper paper,
                                     Map<Integer, Integer> answers) {
        Map<String, Integer> sums = new LinkedHashMap<>();
        for (String t : List.of("R", "I", "A", "S", "E", "C")) {
            sums.put(t, 0);
        }

        int answered = 0;
        for (ScalePaperParser.Item item : paper.items()) {
            Integer v = answers.get(item.no());
            if (v == null || item.type() == null) {
                continue;
            }
            answered++;
            sums.merge(item.type(), v, Integer::sum);
        }

        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(sums.entrySet());
        sorted.sort((a, b) -> {
            int cmp = Integer.compare(b.getValue(), a.getValue());
            return cmp != 0 ? cmp : a.getKey().compareTo(b.getKey());
        });

        StringBuilder code = new StringBuilder();
        List<Map<String, Object>> list = new ArrayList<>();
        Map<String, String> names = Map.of(
                "R", "现实型", "I", "研究型", "A", "艺术型",
                "S", "社会型", "E", "企业型", "C", "常规型");
        for (int i = 0; i < sorted.size() && i < 3; i++) {
            code.append(sorted.get(i).getKey());
        }
        for (Map.Entry<String, Integer> e : sorted) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", e.getKey());
            m.put("name", names.getOrDefault(e.getKey(), e.getKey()));
            m.put("score", e.getValue());
            // 每型满分 = 题数 × 5，雷达图需要归一化
            m.put("max", 50);
            list.add(m);
        }

        int top3 = sorted.stream().limit(3).mapToInt(Map.Entry::getValue).sum();

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("type", "HOLLAND");
        detail.put("code", code.toString());
        detail.put("scores", list);
        detail.put("answered", answered);

        return new ScoreResult(top3, code.toString(), "三码 " + code, detail, 0);
    }

    // ------------------------------------------------------------------
    // TRAIT：大五、职业锚
    // ------------------------------------------------------------------

    /**
     * 维度累加计分（大五、职业锚）。
     *
     * <p><b>反向题必须在这里处理</b>：大五里有「我不太喜欢变化，习惯的东西最好别动」，
     * 同意它意味着开放性<b>低</b>。若按正向累加，越认同这句话开放性分越高，
     * 整份结果会反过来。反向题的换算用 {@code 6 - value}（5 点量表），
     * 因为 1↔5、2↔4 互为镜像。
     *
     * <p>换算基准 6 来自量表配置的 1~5 区间。若以后换成 7 点量表，
     * 这个 6 要改成 8——所以它读的是配置里的最大 value 加 1，不是写死的常数。
     */
    private ScoreResult scoreTrait(ScalePaperParser.ScalePaper paper,
                                   Map<Integer, Integer> answers) {
        int maxValue = paper.optionSet().stream()
                .mapToInt(o -> o.value() == null ? 5 : o.value())
                .max().orElse(5);
        int reverseBase = maxValue + 1;

        Map<String, Integer> sums = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();

        for (ScalePaperParser.Item item : paper.items()) {
            if (item.dim() == null) {
                continue;
            }
            Integer raw = answers.get(item.no());
            if (raw == null) {
                continue;
            }
            int v = item.reverse() ? reverseBase - raw : raw;
            sums.merge(item.dim(), v, Integer::sum);
            counts.merge(item.dim(), 1, Integer::sum);
        }

        List<Map<String, Object>> list = new ArrayList<>();
        for (Map.Entry<String, Integer> e : sums.entrySet()) {
            int n = counts.getOrDefault(e.getKey(), 1);
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("dim", e.getKey());
            m.put("name", dimName(e.getKey()));
            m.put("score", e.getValue());
            // 平均分更有解释力：「4.2 / 5」比「17 分」直观，且不受题数影响
            m.put("avg", Math.round(e.getValue() * 100f / n) / 100f);
            m.put("max", n * maxValue);
            list.add(m);
        }
        list.sort((a, b) -> {
            int cmp = Integer.compare((Integer) b.get("score"), (Integer) a.get("score"));
            return cmp != 0 ? cmp : ((String) a.get("dim")).compareTo((String) b.get("dim"));
        });

        String top = list.isEmpty() ? "UNKNOWN" : (String) list.get(0).get("dim");
        String topName = list.isEmpty() ? "未判定" : (String) list.get(0).get("name");
        int topScore = list.isEmpty() ? 0 : (Integer) list.get(0).get("score");

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("type", "TRAIT");
        detail.put("top", top);
        detail.put("scores", list);
        detail.put("answered", counts.values().stream().mapToInt(Integer::intValue).sum());

        return new ScoreResult(topScore, top, "主导维度：" + topName, detail, 0);
    }

    /** 维度键 → 中文名。只覆盖已配置的量表，未知键回落原键 */
    private String dimName(String dim) {
        Map<String, String> names = Map.ofEntries(
                Map.entry("O", "开放性"), Map.entry("C", "尽责性"),
                Map.entry("E", "外向性"), Map.entry("A", "宜人性"),
                Map.entry("N", "情绪敏感性"),
                Map.entry("TF", "技术职能"), Map.entry("GM", "管理"),
                Map.entry("AU", "自主独立"), Map.entry("SE", "安全稳定"),
                Map.entry("EC", "创业创新"), Map.entry("SV", "服务奉献"),
                Map.entry("CH", "纯挑战"), Map.entry("LS", "生活整合"),
                Map.entry("EI", "外向 / 内向"), Map.entry("SN", "实感 / 直觉"),
                Map.entry("JP", "判断 / 知觉")
        );
        return names.getOrDefault(dim, dim);
    }

    private JsonNode readRule(String scoringRule) {
        if (scoringRule == null || scoringRule.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readTree(scoringRule);
        } catch (Exception e) {
            log.warn("计分规则解析失败，按 SUM 处理: {}", e.getMessage());
            return null;
        }
    }
}
