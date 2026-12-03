package com.tide.module.record.service.impl;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.common.result.PageResult;
import com.tide.module.record.dto.MoodRecordCreateDTO;
import com.tide.module.record.entity.MoodRecord;
import com.tide.module.record.mapper.MoodRecordMapper;
import com.tide.module.record.service.MoodRecordService;
import com.tide.module.record.vo.MoodRecordVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.List;

/**
 * 心情记录服务实现。
 *
 * <p>三处刻意的处理：
 * <ol>
 *   <li><b>当天已存在时不覆盖、不报错</b>，而是返回提示让用户去编辑。
 *       直接覆盖会让用户「手滑记了两次」时丢掉第一次的内容；</li>
 *   <li><b>唯一键冲突要捕获</b>。先 SELECT 再 INSERT 在并发下仍可能双写，
 *       唯一键才是真约束。捕获 {@link DuplicateKeyException} 转成业务提示，
 *       而不是把数据库的英文异常暴露给前端；</li>
 *   <li><b>删除走软删除 + 乐观锁</b>。物理删除后用户误删无法恢复，
 *       而心情记录恰恰是「删了就想找回来」的数据。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MoodRecordServiceImpl implements MoodRecordService {

    private final MoodRecordMapper moodRecordMapper;

    @Override
    public MoodRecordVO create(Long userId, MoodRecordCreateDTO dto) {
        LocalDate date = dto.getRecordDate();

        // 未来日期由 Bean Validation 拦截；这里再兜一次，防止别的调用方绕过 Controller
        if (date.isAfter(LocalDate.now())) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "不能记录未来的日期");
        }

        MoodRecord exists = moodRecordMapper.selectByUserAndDate(userId, date);
        if (exists != null) {
            // 不覆盖：把已有记录的 id 带出去，前端可直接跳编辑
            throw BizException.of(ErrorCode.DUPLICATE_RECORD,
                    date + " 已有一条记录，可直接修改那条，避免覆盖之前写的备注");
        }

        MoodRecord record = new MoodRecord();
        record.setUserId(userId);
        record.setRecordDate(date);
        record.setMoodScore(dto.getMoodScore());
        record.setIntensity(dto.getIntensity());
        record.setNote(trimToNull(dto.getNote()));

        try {
            moodRecordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            // 并发双写：两个请求同时通过了上面的 SELECT
            log.info("心情记录并发写入冲突 userId={} date={}", userId, date);
            throw BizException.of(ErrorCode.DUPLICATE_RECORD,
                    date + " 已有一条记录，请刷新后重试");
        }

        return MoodRecordVO.of(record);
    }

    @Override
    public PageResult<MoodRecordVO> page(Long userId, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 100);

        long total = moodRecordMapper.countByUser(userId);
        if (total == 0) {
            return PageResult.of(List.of(), 0, safePage, safeSize);
        }

        List<MoodRecordVO> items = moodRecordMapper
                .selectPage(userId, (safePage - 1) * safeSize, safeSize)
                .stream()
                .map(MoodRecordVO::of)
                .toList();

        return PageResult.of(items, total, safePage, safeSize);
    }

    @Override
    public List<MoodRecordVO> recent(Long userId, int days) {
        int safeDays = Math.min(Math.max(days, 1), 366);
        return moodRecordMapper.selectRecent(userId, safeDays)
                .stream()
                .map(MoodRecordVO::of)
                .toList();
    }

    @Override
    public void delete(Long userId, Long id) {
        MoodRecord exist = moodRecordMapper.selectByUserAndId(userId, id);
        if (exist == null) {
            // 不区分「不存在」与「不是你的」：区分会让攻击者能探测哪些 id 存在
            throw BizException.of(ErrorCode.NOT_FOUND, "记录不存在或已删除");
        }

        int rows = moodRecordMapper.softDelete(userId, id, exist.getVersion());
        if (rows == 0) {
            // 条件带 version，影响行数为 0 说明已被并发修改
            throw BizException.of(ErrorCode.CONFLICT);
        }
    }

    /** 空白备注统一存 NULL，避免库里同时存在 '' 与 NULL 两种「空」 */
    private String trimToNull(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }
}
