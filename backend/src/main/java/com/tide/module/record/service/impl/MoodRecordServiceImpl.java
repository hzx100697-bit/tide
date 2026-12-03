package com.tide.module.record.service.impl;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.common.result.PageResult;
import com.tide.module.record.dto.MoodRecordCreateDTO;
import com.tide.module.record.entity.EmotionDict;
import com.tide.module.record.entity.MoodRecord;
import com.tide.module.record.enums.MoodSlot;
import com.tide.module.record.mapper.EmotionDictMapper;
import com.tide.module.record.mapper.MoodRecordMapper;
import com.tide.module.record.service.MoodRecordService;
import com.tide.module.record.vo.MoodRecordVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 心情记录服务实现（FR-09）。
 *
 * <p>四处刻意的处理：
 * <ol>
 *   <li><b>emotionId 必须指向大类</b>。传细分词的 id 会让「大类 + 细分词」的层级关系二义，
 *       统计时无法判断该按哪一层汇总；</li>
 *   <li><b>同一时段已存在时不覆盖、不报错</b>，而是返回提示让用户去编辑。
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
    private final EmotionDictMapper emotionDictMapper;

    /**
     * 大类 code → 效价折算分（1~10）。
     *
     * <p>这个映射只为「日历着色」「趋势图」这些旧逻辑保留。
     * 放常量表而不是查库算：valence 是 1~5 的粗粒度坐标，
     * 乘 2 刚好落在 1~10，无需四舍五入，也不用每次记录都多查一次库。
     * 字典里新增大类时这里查不到，{@link #scoreOf} 会兜底为 5（中性），
     * 不会因为漏配就让新大类记不上。
     */
    private static final Map<String, Integer> CATEGORY_SCORE = Map.of(
            "JOY", 9,
            "CALM", 7,
            "TIRED", 5,
            "LOW", 3,
            "IRRITATE", 3,
            "ANXIETY", 3,
            "ANGRY", 2,
            "SHAME", 1
    );

    @Override
    public MoodRecordVO create(Long userId, MoodRecordCreateDTO dto) {
        LocalDate date = dto.getRecordDate();

        // 未来日期由 Bean Validation 拦截；这里再兜一次，防止别的调用方绕过 Controller
        if (date.isAfter(LocalDate.now())) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "不能记录未来的日期");
        }

        EmotionDict category = emotionDictMapper.selectById(dto.getEmotionId());
        if (category == null) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "心情大类不存在");
        }
        if (category.getParentId() != null) {
            // 用户把细分词的 id 当大类传了。这条提示要说清「该传哪个」，
            // 只说「参数不合法」会让人反复试。
            throw BizException.of(ErrorCode.VALIDATION_FAILED,
                    "「" + category.getName() + "」是细分情绪词，请改为选择它所属的大类");
        }

        MoodSlot slot = resolveSlot(dto.getSlot());

        MoodRecord exists = moodRecordMapper.selectByUserDateSlot(userId, date, slot.name());
        if (exists != null) {
            // 不覆盖：提示里带上「哪个时段」，用户才知道是该改这条还是换个时段记
            throw BizException.of(ErrorCode.DUPLICATE_RECORD,
                    date + " " + slot.label() + "已有一条记录，可直接修改那条，避免覆盖之前写的备注");
        }

        MoodRecord record = new MoodRecord();
        record.setUserId(userId);
        record.setRecordDate(date);
        record.setEmotionId(category.getId());
        record.setEmotionWord(trimToNull(dto.getEmotionWord()));
        record.setSlot(slot.name());
        record.setIsPrimary(1);
        record.setMoodScore(scoreOf(category.getCode()));
        record.setIntensity(dto.getIntensity());
        record.setNote(trimToNull(dto.getNote()));

        try {
            moodRecordMapper.insert(record);
        } catch (DuplicateKeyException e) {
            // 并发双写：两个请求同时通过了上面的 SELECT
            log.info("心情记录并发写入冲突 userId={} date={} slot={}", userId, date, slot);
            throw BizException.of(ErrorCode.DUPLICATE_RECORD,
                    date + " " + slot.label() + "已有一条记录，请刷新后重试");
        }

        return toVO(record, category);
    }

    @Override
    public PageResult<MoodRecordVO> page(Long userId, int page, int size) {
        int safePage = Math.max(page, 1);
        int safeSize = Math.min(Math.max(size, 1), 100);

        long total = moodRecordMapper.countByUser(userId);
        if (total == 0) {
            return PageResult.of(List.of(), 0, safePage, safeSize);
        }

        Map<Long, EmotionDict> categories = loadCategories();
        List<MoodRecordVO> items = moodRecordMapper
                .selectPage(userId, (safePage - 1) * safeSize, safeSize)
                .stream()
                .map(e -> toVO(e, categories.get(e.getEmotionId())))
                .toList();

        return PageResult.of(items, total, safePage, safeSize);
    }

    @Override
    public List<MoodRecordVO> recent(Long userId, int days) {
        int safeDays = Math.min(Math.max(days, 1), 366);
        Map<Long, EmotionDict> categories = loadCategories();
        return moodRecordMapper.selectRecent(userId, safeDays)
                .stream()
                .map(e -> toVO(e, categories.get(e.getEmotionId())))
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

    // ------------------------------------------------------------------
    // 私有辅助
    // ------------------------------------------------------------------

    /**
     * 时段兜底：传了就用传的，没传或传了认不出的值，按当前时间猜一个。
     *
     * <p>认不出的值不报错而是兜底，是因为时段只是「分组维度」，
     * 用户并不会因为时段写错而损失任何内容。为一个不影响数据正确性的
     * 辅助字段拦住用户提交，代价大于收益。
     */
    private MoodSlot resolveSlot(String raw) {
        MoodSlot slot = MoodSlot.parse(raw);
        return slot != null ? slot : MoodSlot.guessFromHour(LocalDateTime.now().getHour());
    }

    private int scoreOf(String categoryCode) {
        return CATEGORY_SCORE.getOrDefault(categoryCode, 5);
    }

    /**
     * 一次性取出全部大类，供列表/日历批量翻译名字。
     *
     * <p>不用「遍历记录逐个查库」——那是典型的 N+1：
     * 一页 20 条就是 20 次查询，日历页一次要 30 天数据更严重。
     * 字典总共 8 行，一次全取的成本可以忽略。
     */
    private Map<Long, EmotionDict> loadCategories() {
        Map<Long, EmotionDict> map = new HashMap<>();
        for (EmotionDict e : emotionDictMapper.selectCategories()) {
            map.put(e.getId(), e);
        }
        return map;
    }

    private MoodRecordVO toVO(MoodRecord e, EmotionDict category) {
        MoodRecordVO v = MoodRecordVO.of(e);
        if (category != null) {
            v.setEmotionName(category.getName());
        }
        MoodSlot slot = MoodSlot.parse(e.getSlot());
        v.setSlotLabel(slot != null ? slot.label() : e.getSlot());
        return v;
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
