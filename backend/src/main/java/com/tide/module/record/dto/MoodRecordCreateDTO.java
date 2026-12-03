package com.tide.module.record.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 新建心情记录入参（FR-09）。
 *
 * <p>四个维度对应需求书原文：
 * <ol>
 *   <li>{@code emotionId} —— 心情大类，必填</li>
 *   <li>{@code emotionWord} —— 细分情绪词，选填</li>
 *   <li>{@code intensity} —— 强度 0~100，必填</li>
 *   <li>{@code note} —— 文字备注，选填</li>
 * </ol>
 *
 * <p>校验只做「格式与范围」，不判断业务含义：
 * 日期是否未来、emotionId 是否真是大类、该时段是否已有记录，
 * 都属于业务规则，在 Service 里判断——因为 Bean Validation 拿不到数据库，
 * 也无法给出「这个时段已有记录」这类需要查库才能确定的提示。
 */
@Data
public class MoodRecordCreateDTO {

    @NotNull(message = "请选择日期")
    @PastOrPresent(message = "不能记录未来的日期")
    private LocalDate recordDate;

    /**
     * 情绪大类 id。
     *
     * <p>必填，且 Service 会校验它指向的确实是一个大类（parent_id 为 NULL）。
     * 若允许用户传细分词的 id，同一条记录就会既「属于焦虑大类」又「本身就是心慌」，
     * 大类与细分词的关系变得二义，统计时无法判断该按哪个汇总。
     */
    @NotNull(message = "请选择心情大类")
    private Long emotionId;

    /**
     * 细分情绪词，如「心慌」。
     *
     * <p>存文本而不是 id，是允许用户用字典外的词描述自己。
     * 但长度限制到 32，与数据库列一致——放太长会让列表页排版崩掉，
     * 而这种内容多半是误粘贴。
     */
    @Size(max = 32, message = "情绪词最多 32 个字")
    private String emotionWord;

    /**
     * 时段：MORNING / NOON / EVENING / DAY。
     *
     * <p>不传时由 Service 按当前时间猜一个，而不是报错——用户只是想快速记一笔时，
     * 逼他先选时段是多余的负担。填空串也走同样的兜底逻辑。
     */
    @Size(max = 16, message = "时段参数不合法")
    private String slot;

    /**
     * 强度 0~100。
     *
     * <p>为什么下限是 0 而不是 1：FR-09 原文写的是 0~100。
     * 0 有实际含义——「选了某个情绪，但几乎感觉不到」，
     * 这与「没记录」不同，前者是一条真实数据，会计入当日情绪分布。
     */
    @NotNull(message = "请选择情绪强度")
    @Min(value = 0, message = "强度最低为 0")
    @Max(value = 100, message = "强度最高为 100")
    private Integer intensity;

    /**
     * 备注不做内容校验，只限长度。
     * 不对用户写的内容做「质量」判断——一旦开始评价，记录就会变成表演。
     */
    @Size(max = 1000, message = "备注最多 1000 字")
    private String note;

    /**
     * 心情色彩配方（FR-10）。选填——用户可以只记情绪不选颜色。
     *
     * <p>传的是「哪几个色块、各自权重」，不是最终色值。
     * 由后端重算混合结果，而不是信任前端传来的 HEX：
     * 若让前端提交最终色，同一组色块在不同客户端可能得到不同结果，
     * 而 FR-10 的验收条件明确要求「同输入必得同输出」。
     */
    @Size(max = 4, message = "最多混合 4 种颜色")
    private java.util.List<ColorIngredient> colors;

    /**
     * 一个色块及其权重。
     *
     * @param hex    色值，形如 #e8a87c
     * @param weight 权重，不传按 1 处理
     */
    public record ColorIngredient(String hex, Double weight) {
    }

    /**
     * 用户自定义的色名（FR-10 第 7 步），选填。
     *
     * <p>「雨后的青苔色」这种命名只有用户自己能给。
     * 给了就优先展示，系统色名仍然保留在库里，
     * 这样用户改完还能反悔，也便于以后统计「用户更喜欢怎么描述自己的心情」。
     */
    @Size(max = 32, message = "色名最多 32 个字")
    private String colorName;
}
