package com.tide.module.diary.service;

import com.tide.common.result.PageResult;
import com.tide.module.diary.dto.DiarySaveDTO;
import com.tide.module.diary.vo.DiaryVOs;

import java.time.LocalDate;
import java.util.List;

public interface DiaryService {

    DiaryVOs.DiaryDetailVO create(Long userId, DiarySaveDTO dto);

    DiaryVOs.DiaryDetailVO update(Long userId, Long id, DiarySaveDTO dto);

    PageResult<DiaryVOs.DiarySummaryVO> page(Long userId, String status, int page, int size);

    DiaryVOs.DiaryDetailVO detail(Long userId, Long id);

    void delete(Long userId, Long id);

    /** 最近一份未完成草稿，供「意外退出后可恢复」 */
    DiaryVOs.DiaryDetailVO latestDraft(Long userId);

    /** 编辑器静态配置：背景预设、表情分组、今天的心情 */
    DiaryVOs.EditorConfigVO editorConfig(Long userId);

    /** 日历角标：某月哪些天有日记 */
    List<String> datesWithDiary(Long userId, LocalDate from, LocalDate to);
}
