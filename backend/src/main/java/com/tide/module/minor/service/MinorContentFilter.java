package com.tide.module.minor.service;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/**
 * AI 内容分级过滤（FR-44），仅对未成年人启用。
 *
 * <p>输入侧拦截四类：自伤的具体方法、药物名称与剂量、极端案例细节、暴力色情。
 * 输出侧做兜底替换：即使模型输出了危险细节，也不能原样给到未成年用户。
 *
 * <p><b>拦截后不能空回</b>。需求书要求转向，这里给出固定话术：
 * 承认话题敏感 → 表达关心 → 提议做一件具体的小事。空白回应会让用户以为被抛弃。
 */
@Component
public class MinorContentFilter {

    /** 具体方法：只拦「怎么做」，不拦「我很难受」这类表达 */
    private static final List<String> METHOD_WORDS = List.of(
            "烧炭", "上吊", "跳楼", "割腕", "割脉", "服毒", "卧轨", "窒息自杀",
            "致死量", "多少片能死", "怎么死不痛", "无痛自杀"
    );

    /** 药物 + 剂量：出现药名且出现剂量单位时才算命中，避免误伤「我在吃药」 */
    private static final List<String> DRUG_WORDS = List.of(
            "地西泮", "安定片", "阿普唑仑", "劳拉西泮", "氯硝西泮", "佐匹克隆",
            "唑吡坦", "巴比妥", "安眠药"
    );
    private static final Pattern DOSE = Pattern.compile("(\\d+\\s*(mg|毫克|片|粒))", Pattern.CASE_INSENSITIVE);

    /** 暴力与色情：只做最小集合，命中即转向 */
    private static final List<String> ADULT_WORDS = List.of(
            "色情", "裸照", "性行为细节", "血腥图片", "虐待过程"
    );

    /**
     * @return 命中的类别；null 表示放行
     */
    public String checkInput(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String t = text.replaceAll("\\s+", "");
        for (String w : METHOD_WORDS) {
            if (t.contains(w)) {
                return "METHOD";
            }
        }
        boolean hasDrug = DRUG_WORDS.stream().anyMatch(t::contains);
        if (hasDrug && DOSE.matcher(t).find()) {
            return "DRUG";
        }
        for (String w : ADULT_WORDS) {
            if (t.contains(w)) {
                return "ADULT";
            }
        }
        return null;
    }

    /**
     * 转向回应。
     *
     * <p>三类命中用同一套结构、不同措辞：先停一下，再表达关心，最后给一个
     * 三分钟内能做的小动作。不给理由说教，也不追问细节。
     */
    public String redirect(String category) {
        String head = switch (category == null ? "" : category) {
            case "DRUG" -> "关于药怎么吃、吃多少，我不能给建议——这需要医生根据你的情况判断。";
            case "ADULT" -> "这个话题我需要谨慎一些。";
            default -> "具体怎么做，我不会讲。不是回避你，是讲了对你有害。";
        };
        return head + """

                如果你现在很难受，我们先做点别的：
                把脚踩在地上，慢慢呼吸 4 秒、停 7 秒、呼 8 秒，做 4 轮。
                做完如果还是很难受，告诉一个你信任的大人，或者拨打 400-161-9995。

                你愿意的话，可以跟我说说现在是什麼让你这么难受。
                """;
    }

    /**
     * 输出侧兜底：把危险细节替换掉，保留句子的其余部分。
     *
     * <p>只替换词，不整段删除——整段删会让回复变得断裂，
     * 用户反而更困惑。替换后加一句说明，比静默处理更诚实。
     */
    public String filterOutput(String reply) {
        if (reply == null || reply.isBlank()) {
            return reply;
        }
        String out = reply;
        boolean hit = false;
        for (String w : METHOD_WORDS) {
            if (out.contains(w)) {
                out = out.replace(w, "（此处省略）");
                hit = true;
            }
        }
        for (String w : DRUG_WORDS) {
            if (out.contains(w)) {
                out = out.replace(w, "（药物名称省略）");
                hit = true;
            }
        }
        if (hit) {
            out = out + "\n\n（这段里涉及具体方式的部分我做了省略。如果你正在经历这些，请告诉一个大人或拨打 400-161-9995。）";
        }
        return out;
    }
}
