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
 * <p>校验只做「格式与范围」，不判断业务含义：
 * 日期是否未来、当天是否已存在，都属于业务规则，在 Service 里判断——
 * 因为 Bean Validation 拿不到数据库，也无法给出「该日期已有记录」这类提示。
 */
@Data
public class MoodRecordCreateDTO {

    @NotNull(message = "请选择日期")
    @PastOrPresent(message = "不能记录未来的日期")
    private LocalDate recordDate;

    @NotNull(message = "请选择心情分数")
    @Min(value = 1, message = "分数最低为 1")
    @Max(value = 10, message = "分数最高为 10")
    private Integer moodScore;

    @NotNull(message = "请选择感受强度")
    @Min(value = 1, message = "强度最低为 1")
    @Max(value = 10, message = "强度最高为 10")
    private Integer intensity;

    /**
     * 备注不做内容校验，只限长度。
     * 不对用户写的内容做「质量」判断——一旦开始评价，记录就会变成表演。
     */
    @Size(max = 1000, message = "备注最多 1000 字")
    private String note;
}
