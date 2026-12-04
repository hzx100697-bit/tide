package com.tide.module.exercise.thought.service;

import com.tide.common.result.PageResult;
import com.tide.module.exercise.thought.dto.ThoughtRecordCreateDTO;
import com.tide.module.exercise.thought.vo.ThoughtRecordVO;

import java.util.List;

public interface ThoughtRecordService {

    /** 新建。允许只写一两栏——「每步可暂存」是 FR-19 的交互要求 */
    ThoughtRecordVO create(Long userId, ThoughtRecordCreateDTO dto);

    ThoughtRecordVO update(Long userId, Long id, ThoughtRecordCreateDTO dto);

    PageResult<ThoughtRecordVO> page(Long userId, int page, int size);

    ThoughtRecordVO detail(Long userId, Long id);

    void delete(Long userId, Long id);

    /** 认知扭曲学习库（FR-21），10 类全量 */
    List<ThoughtRecordVO.DistortionVO> distortionLibrary();

    /** 单个扭曲的详情（FR-21 详情页） */
    ThoughtRecordVO.DistortionVO distortionDetail(String code);
}
