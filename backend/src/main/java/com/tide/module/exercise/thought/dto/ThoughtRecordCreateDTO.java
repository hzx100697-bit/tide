package com.tide.module.exercise.thought.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 七栏思维记录入参（FR-19）。
 *
 * <p><b>「情境或自动思维至少填一项」为什么不能写成两个 @NotBlank</b>：
 * 需求书 FR-19 规则原文是「情境或自动思维至少填一项」——是「或」。
 * 早期版本写成两者都必填，等于替用户加了一条需求书没有的限制：
 * 有人只想把那句刺人的话记下来，说不出具体场景，这种记录同样有价值。
 * 跨字段的「或」关系 Bean Validation 的表达力有限，放在 Service 里判断。
 *
 * <p>其余五栏一律选填，也不是偷懒：用户常常写到第 5 栏就写不动了，
 * 这时<b>保存下来比写完整更重要</b>。若强制七栏，绝大多数人会在第 5 栏
 * （反对证据）放弃，而那恰恰是最难写、也最需要先被「留个位置」的一栏。
 * 「每步可暂存」正是需求书 FR-19 交互里明确要求的。
 */
@Data
public class ThoughtRecordCreateDTO {

    /**
     * 各栏统一 500 字上限。
     *
     * <p>需求书 FR-19 异常处理写的是「内容超 500 字提示精简」。
     * 这里做成硬校验而不是软提示，是因为后端没有任何位置能「提示」后继续保存——
     * 若允许超长入库，提示就变成一个前端才看得见的东西，
     * 而接口被别的客户端调用时完全不生效。提示文案本身写成「建议精简」，语气是建议。
     */
    @Size(max = 500, message = "内容超过 500 字了，建议精简一下再保存")
    private String situation;

    @Size(max = 500, message = "内容超过 500 字了，建议精简一下再保存")
    private String autoThought;

    @Size(max = 500, message = "内容超过 500 字了，建议精简一下再保存")
    private String evidenceFor;

    @Size(max = 500, message = "内容超过 500 字了，建议精简一下再保存")
    private String evidenceAgainst;

    @Size(max = 500, message = "内容超过 500 字了，建议精简一下再保存")
    private String alternative;

    @Size(max = 500, message = "内容超过 500 字了，建议精简一下再保存")
    private String outcome;

    /**
     * 第 3 栏：情绪及强度。上限 8 条，与需求书一致。
     *
     * <p>限 8 条是产品判断：一条记录里塞十几种情绪，说明还没分清主次，
     * 此时该做的是先挑出最主要的几种。界面上也不会有 8 个以上的位置。
     */
    @Valid
    @Size(max = 8, message = "一次最多记录 8 种情绪")
    private List<EmotionItem> emotions;

    /**
     * 第 6 栏：命中的认知扭曲编码，如 {@code ["allornothing","filter"]}。
     *
     * <p>传编码数组而不是逗号串，拼串由后端做：
     * 前端直接拼容易拼出 {@code a,,b} 或带空格的形式，之后统计又得清洗一遍。
     * 限 10 个，与字典规模一致——选满也只有 10 类可选。
     */
    @Size(max = 10, message = "扭曲类型最多 10 个")
    private List<String> distortionCodes;

    /** 是否采纳了 AI 的建议。用户手动选的传 false */
    private Boolean aiSuggested;

    /**
     * 来源：USER / TEMPLATE / AI。
     *
     * <p>传了就用传的，没传按 USER。这个字段的价值在于回答
     * 「从模板开始的记录是不是写得更完整」——没有它，模板功能好不好用只能靠猜。
     */
    @Size(max = 16, message = "来源参数不合法")
    private String source;

    /** 事情实际发生的时间，选填。为空时按写入时间处理 */
    private java.time.LocalDateTime occurredAt;

    /**
     * 一条情绪。
     *
     * @param name           情绪名
     * @param intensity      练习前强度 0~100
     * @param intensityAfter 练习后强度 0~100，可空
     */
    public record EmotionItem(
            @jakarta.validation.constraints.NotBlank(message = "请填写情绪名称")
            @Size(max = 32, message = "情绪名称最多 32 个字")
            String name,

            @Min(value = 0, message = "强度最低为 0")
            @Max(value = 100, message = "强度最高为 100")
            Integer intensity,

            @Min(value = 0, message = "强度最低为 0")
            @Max(value = 100, message = "强度最高为 100")
            Integer intensityAfter
    ) {
    }
}
