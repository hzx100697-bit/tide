package com.tide.module.record.service;

import com.tide.module.record.vo.EmotionCategoryVO;

import java.util.List;

/** 情绪字典服务（FR-09 维度①②）。 */
public interface EmotionDictService {

    /** 取「大类 + 各自细分词」的两级结构，供录入页渲染 */
    List<EmotionCategoryVO> tree();
}
