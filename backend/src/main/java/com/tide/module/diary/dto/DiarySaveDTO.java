package com.tide.module.diary.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDate;

/**
 * 新建 / 保存日记（FR-13）。
 *
 * <p><b>草稿允许几乎全空</b>：需求书要求「每 30 秒自动保存草稿」，
 * 用户刚打开编辑器、一个字没写时就该能存下。若要求标题必填，
 * 自动保存会在第一秒就反复失败，弹一堆错误提示。
 * 所以这里除日期外全部选填，空草稿的合法性由 Service 按状态判断。
 */
@Data
public class DiarySaveDTO {

    /**
     * 日记所属日期。
     *
     * <p>允许补写过去（「昨天没写完，今天补上」），但不能写未来——
     * 未来的日记在日历上会显示成一个还没发生的角标，没有意义。
     */
    @PastOrPresent(message = "不能写未来日期的日记")
    private LocalDate entryDate;

    @Size(max = 128, message = "标题最多 128 个字")
    private String title;

    /**
     * 正文 HTML。
     *
     * <p>长度上限按「压缩前的 HTML」算 20 万字符，约合几万字的富文本。
     * 需求书没规定字数上限，但数据库是 MEDIUMTEXT（16MB），
     * 不设限就等着有人贴一整本书进来把行撑爆。
     */
    @Size(max = 200_000, message = "正文太长了，建议分成几篇写")
    private String content;

    /** 纸张背景预设键。8~12 种，非法值回落 plain */
    @Size(max = 32, message = "背景参数不合法")
    private String background;

    /**
     * 状态：DRAFT 草稿 / PUBLISHED 已完成。
     *
     * <p>不传时按 PUBLISHED 处理——用户点「保存」通常是想完成这篇，
     * 而不是想再存一次草稿。
     */
    @Size(max = 16, message = "状态参数不合法")
    private String status;

    /**
     * 关联的心情记录 id，选填。
     *
     * <p>必须校验归属：不校验的话，把 moodRecordId 填成别人的，
     * 日记里就会显示别人那天的情绪色彩——这既是越权读取，也会让用户困惑。
     */
    private Long moodRecordId;

    /** 自动保存时传 true，只更新草稿时间，不改变 DRAFT/PUBLISHED 状态 */
    private Boolean autoSave;
}
