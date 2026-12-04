package com.tide.module.exercise.thought.mapper;

import com.tide.module.exercise.thought.entity.DistortionTag;
import org.apache.ibatis.annotations.Mapper;

import java.util.List;

/**
 * 认知扭曲字典 Mapper。
 *
 * <p>没有 userId 参数，因为这张表是全局配置而非用户数据。
 * 也没有分页：十个条目一次取完，分页反而让前端多写一屏逻辑。
 */
@Mapper
public interface DistortionTagMapper {

    List<DistortionTag> selectAll();

    DistortionTag selectByCode(String code);
}
