package com.tide.module.diary.mapper;

import com.tide.module.diary.entity.DiaryEntry;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

/**
 * 日记 Mapper。
 *
 * <p>同一条底线：查询都带 userId。日记是全部功能里最私密的一块——
 * 里面写着用户不会对任何人说的话。
 */
@Mapper
public interface DiaryMapper {

    int insert(DiaryEntry entry);

    int update(DiaryEntry entry);

    /** 列表：默认只看已发布，草稿单独取 */
    List<DiaryEntry> selectPage(@Param("userId") Long userId,
                                @Param("status") String status,
                                @Param("offset") int offset,
                                @Param("size") int size);

    long countByUser(@Param("userId") Long userId, @Param("status") String status);

    DiaryEntry selectByUserAndId(@Param("userId") Long userId, @Param("id") Long id);

    /**
     * 取最近一份未完成的草稿。
     *
     * <p>「意外退出后可恢复」的实现方式：打开编辑器时先问有没有草稿，
     * 有就提示恢复。只取一份——同时挂多份草稿，用户不知道该恢复哪一份。
     */
    DiaryEntry selectLatestDraft(@Param("userId") Long userId);

    /**
     * 某天是否写过日记，供日历页「有日记」角标（FR-13 / FR-18）。
     *
     * <p>批量查而不是逐日查：日历一次要显示一整月。
     */
    List<LocalDate> selectDatesWithDiary(@Param("userId") Long userId,
                                         @Param("from") LocalDate from,
                                         @Param("to") LocalDate to);

    int softDelete(@Param("userId") Long userId,
                   @Param("id") Long id,
                   @Param("version") int version);

    /** 仪表盘用：最近 N 天的日记数量 */
    int countSince(@Param("userId") Long userId, @Param("days") int days);

    /** 校验 moodRecordId 归属，防止把日记挂到别人的记录上 */
    boolean moodRecordBelongsToUser(@Param("userId") Long userId,
                                    @Param("moodRecordId") Long moodRecordId);

    /** 供批量校验用：返回属于该用户的那些记录 id */
    List<Long> filterOwnedMoodRecordIds(@Param("userId") Long userId,
                                        @Param("ids") Collection<Long> ids);
}
