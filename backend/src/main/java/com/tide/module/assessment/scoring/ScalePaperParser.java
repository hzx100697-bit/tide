package com.tide.module.assessment.scoring;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * 把 {@code scale_definition.items_json} 解析成可计分的结构。
 *
 * <p>数据形状（见 V6/V7 迁移脚本）：
 * <pre>
 * {"optionSet":[{"text":"…","value":0},…],     ← 全卷共用选项
 *  "items":[{"no":1,"text":"…","dim":"…","type":"…","component":"…","reverse":true,
 *            "options":[…]}]}                    ← 单题选项可选，优先于 optionSet
 * </pre>
 *
 * <p>解析失败不抛异常，返回空卷。理由：题库是配置数据，
 * 一条配错的 JSON 不应该让整个测评板块 500——
 * 列表页还能正常显示「这个量表暂时不可用」，比白屏好。
 */
@Slf4j
@Component
public class ScalePaperParser {

    private final ObjectMapper objectMapper;

    public ScalePaperParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ScalePaper parse(String itemsJson) {
        if (itemsJson == null || itemsJson.isBlank()) {
            return ScalePaper.empty();
        }
        try {
            JsonNode root = objectMapper.readTree(itemsJson);
            List<Option> optionSet = readOptions(root.get("optionSet"));

            List<Item> items = new ArrayList<>();
            JsonNode arr = root.get("items");
            if (arr != null && arr.isArray()) {
                for (JsonNode n : arr) {
                    List<Option> own = readOptions(n.get("options"));
                    items.add(new Item(
                            n.path("no").asInt(items.size() + 1),
                            n.path("text").asText(""),
                            n.path("dim").asText(null),
                            n.path("type").asText(null),
                            n.path("component").asText(null),
                            n.path("reverse").asBoolean(false),
                            own.isEmpty() ? optionSet : own
                    ));
                }
            }
            return new ScalePaper(optionSet, items);
        } catch (Exception e) {
            log.error("量表题目解析失败: {}", e.getMessage());
            return ScalePaper.empty();
        }
    }

    private List<Option> readOptions(JsonNode node) {
        List<Option> list = new ArrayList<>();
        if (node == null || !node.isArray()) {
            return list;
        }
        for (JsonNode o : node) {
            // value 缺失时按下标兜底：某些量表（MBTI）靠下标而非 value 计分
            Integer value = o.has("value") ? o.get("value").asInt() : list.size();
            list.add(new Option(
                    o.path("text").asText(""),
                    value,
                    o.path("dim").asText(null),
                    o.path("pole").asText(null)
            ));
        }
        return list;
    }

    /**
     * 一份解析好的量表。
     *
     * @param optionSet 全卷共用选项
     * @param items     题目
     */
    public record ScalePaper(List<Option> optionSet, List<Item> items) {
        static ScalePaper empty() {
            return new ScalePaper(List.of(), List.of());
        }

        public boolean isEmpty() {
            return items.isEmpty();
        }

        /** 按题号找题。找不到返回 null——作答里带着已删除的题号是可能的 */
        public Item byNo(int no) {
            for (Item i : items) {
                if (i.no() == no) {
                    return i;
                }
            }
            return null;
        }
    }

    /**
     * 一道题。
     *
     * @param dim       维度键。MBTI 用 EI/SN/TF/JP，大五用 O/C/E/A/N，职业锚用八个锚
     * @param type      RIASEC 的类型键 R/I/A/S/E/C；其他量表为 null
     * @param component PSQI 的成分键 C1~C7；其他量表为 null
     * @param reverse   反向计分。大五里有「我不太喜欢变化」这类题，
     *                  同意它其实意味着开放性低，必须反过来算
     */
    public record Item(int no, String text, String dim, String type, String component,
                       boolean reverse, List<Option> options) {
    }

    /**
     * 一个选项。
     *
     * @param value 分值。SUM/HOLLAND/TRAIT 直接用它
     * @param dim   选项所属维度（MBTI 强制二选一用）
     * @param pole  选项所属极（E/I、S/N、T/F、J/P）
     */
    public record Option(String text, Integer value, String dim, String pole) {
    }
}
