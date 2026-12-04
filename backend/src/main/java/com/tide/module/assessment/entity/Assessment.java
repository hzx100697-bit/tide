package com.tide.module.assessment.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 一次测评，对应 {@code assessment} 表。
 *
 * <p><b>为什么要区分 DRAFT 与 SUBMITTED</b>：
 * FR-26 的 PSQI 有 19 题、预计 5~8 分钟，中途被打断是常态。
 * 只有「提交」之后才有分数，草稿存在的意义就是让「做到一半关掉」
 * 不等于白做。这也是设计书 A.5 里 {@code PATCH /answers 支持中断续答} 的前提。
 *
 * <p>ABANDONED 用来区分「用户主动放弃」与「草稿还挂着」。
 * 统计完成率时这两种必须分开，否则把「放弃」算成「未完成」会低估放弃率。
 */
@Data
public class Assessment {

    private Long id;
    private Long userId;
    private String scaleCode;

    /** DRAFT / SUBMITTED / ABANDONED */
    private String status;

    private LocalDateTime startedAt;
    private LocalDateTime submittedAt;
    private Integer deleted;
}
