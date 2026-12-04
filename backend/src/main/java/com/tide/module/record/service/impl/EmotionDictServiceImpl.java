package com.tide.module.record.service.impl;

import com.tide.module.record.entity.EmotionDict;
import com.tide.module.record.mapper.EmotionDictMapper;
import com.tide.module.record.service.EmotionDictService;
import com.tide.module.record.vo.EmotionCategoryVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 情绪字典服务实现。
 *
 * <p>只有一次数据库查询，组装全在内存里完成。字典数据量固定在几十行的量级，
 * 缓存反而不划算——加一层缓存就要处理失效，而它的变更频率低到
 * 「重启一次服务就够」的程度。
 * FR-09 每日心情记录（情绪字典）
 */
@Service
@RequiredArgsConstructor
public class EmotionDictServiceImpl implements EmotionDictService {

    private final EmotionDictMapper emotionDictMapper;

    @Override
    public List<EmotionCategoryVO> tree() {
        List<EmotionDict> all = emotionDictMapper.selectAllEnabled();

        // 先建大类，顺序即 sort_no 顺序；LinkedHashMap 保住这个顺序
        Map<Long, EmotionCategoryVO> byId = new LinkedHashMap<>();
        for (EmotionDict e : all) {
            if (e.getParentId() == null) {
                EmotionCategoryVO vo = new EmotionCategoryVO();
                vo.setId(e.getId());
                vo.setCode(e.getCode());
                vo.setName(e.getName());
                vo.setWords(new ArrayList<>());
                byId.put(e.getId(), vo);
            }
        }

        // 再挂细分词。父级不存在时静默跳过：
        // 出现这种数据说明大类被禁用而子项没跟着禁用，
        // 此时把子项丢掉比让它悬空、在页面上渲染出一个点不进去的词要好。
        for (EmotionDict e : all) {
            if (e.getParentId() == null) {
                continue;
            }
            EmotionCategoryVO parent = byId.get(e.getParentId());
            if (parent == null) {
                continue;
            }
            EmotionCategoryVO.Word w = new EmotionCategoryVO.Word();
            w.setId(e.getId());
            w.setCode(e.getCode());
            w.setName(e.getName());
            parent.getWords().add(w);
        }

        return new ArrayList<>(byId.values());
    }
}
