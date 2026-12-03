package com.tide.module.record.service;

import com.tide.common.result.PageResult;
import com.tide.module.record.dto.MoodRecordCreateDTO;
import com.tide.module.record.vo.MoodRecordVO;

import java.util.List;

/** 心情记录服务接口（FR-09 ~ FR-11）。 */
public interface MoodRecordService {

    MoodRecordVO create(Long userId, MoodRecordCreateDTO dto);

    PageResult<MoodRecordVO> page(Long userId, int page, int size);

    /** 最近 N 天，供首页连续天数与日历着色 */
    List<MoodRecordVO> recent(Long userId, int days);

    void delete(Long userId, Long id);
}
