package com.tide.module.review.service.impl;

import com.tide.module.assessment.entity.AssessmentResult;
import com.tide.module.assessment.entity.ScaleDefinition;
import com.tide.module.assessment.mapper.AssessmentMapper;
import com.tide.module.diary.mapper.DiaryMapper;
import com.tide.module.review.mapper.ReviewMapper;
import com.tide.module.review.service.DashboardService;
import com.tide.module.review.vo.DashboardVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 仪表盘聚合（FR-40）。
 *
 * <p><b>一处必须解释的口径</b>：连续记录天数怎么算。
 * FR-42 写的是「每日有任一记录即计打卡；中断后从 1 重计」。
 * 这里的实现是：把三张表的日期取并集后倒序扫，从今天（或昨天）开始数，
 * 遇到断档就停。
 *
 * <p>为什么允许从「昨天」开始算：用户早上打开应用时，今天还没记录，
 * 如果严格要求从今天起算，连续 30 天会在每天早上显示成 0，
 * 到晚上记录后才跳回 31——这种跳变会让人以为数据丢了。
 *
 * <p>为什么用服务器时区而不是浏览器时区：统计口径必须唯一。
 * 若按浏览器时区算，同一份数据在不同设备上会得出不同的连续天数。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DashboardServiceImpl implements DashboardService {

    private final ReviewMapper reviewMapper;
    private final AssessmentMapper assessmentMapper;
    private final DiaryMapper diaryMapper;

    /** 允许的天数档位。需求书 FR-40 写的是「支持 7/30/90 天切换」 */
    private static final List<Integer> ALLOWED_DAYS = List.of(7, 30, 90);

    @Override
    public DashboardVO dashboard(Long userId) {
        return dashboard(userId, 7);
    }

    @Override
    public DashboardVO dashboard(Long userId, int days) {
        int d = ALLOWED_DAYS.contains(days) ? days : 7;
        LocalDate today = LocalDate.now();
        LocalDate from = today.minusDays(d - 1L);

        DashboardVO vo = new DashboardVO();
        vo.setDays(d);

        // ---- 今日心情 ----
        Map<String, Object> todayMood = reviewMapper.selectTodayMood(userId, today);
        if (todayMood != null && !todayMood.isEmpty()) {
            DashboardVO.TodayMood tm = new DashboardVO.TodayMood();
            tm.setId(toLong(todayMood.get("id")));
            tm.setEmotionName(toStr(todayMood.get("emotionName")));
            tm.setEmotionWord(toStr(todayMood.get("emotionWord")));
            tm.setIntensity(toInt(todayMood.get("intensity")));
            tm.setColorHex(toStr(todayMood.get("colorHex")));
            // 自定义名优先展示，与心情记录页保持一致
            String custom = toStr(todayMood.get("customName"));
            tm.setColorName(custom != null ? custom : toStr(todayMood.get("autoName")));
            tm.setSlot(toStr(todayMood.get("slot")));
            vo.setToday(tm);
        }

        // ---- 连续天数与累计 ----
        // 连续天数要看更长的历史，不能只看 7 天，否则连续 40 天会被显示成 7
        List<LocalDate> activeDates =
                reviewMapper.selectActiveDates(userId, today.minusDays(400));
        vo.setStreak(calcStreak(activeDates, today));
        vo.setRecordDays(reviewMapper.countRecordDays(userId, from));
        vo.setThoughtCount(reviewMapper.countThoughtRecords(userId, from));
        vo.setDiaryCount(diaryMapper.countSince(userId, d));

        // ---- 情绪曲线 ----
        vo.setSeries(reviewMapper.selectDailySeries(userId, from));

        // ---- 情绪分布 ----
        List<Map<String, Object>> raw = reviewMapper.selectEmotionDistribution(userId, from, 5);
        int total = raw.stream().mapToInt(m -> toInt(m.get("cnt"))).sum();
        List<DashboardVO.EmotionSlice> slices = new ArrayList<>();
        for (Map<String, Object> m : raw) {
            DashboardVO.EmotionSlice s = new DashboardVO.EmotionSlice();
            s.setName(toStr(m.get("name")));
            s.setCount(toInt(m.get("cnt")));
            s.setPercent(total == 0 ? 0 : Math.round(toInt(m.get("cnt")) * 100f / total));
            slices.add(s);
        }
        vo.setEmotions(slices);

        // ---- 睡眠效率 ----
        vo.setSleepEfficiency(reviewMapper.avgSleepEfficiency(userId, from));

        // ---- 最近测评分级 ----
        vo.setAssessments(latestAssessments(userId));

        // ---- 待办行为激活 ----
        vo.setPendingActivities(reviewMapper.selectPendingActivities(userId, 5));

        return vo;
    }

    /**
     * 算连续天数。
     *
     * <p>{@code dates} 必须是倒序的天列表。
     * 起点允许是今天或昨天——早上还没记录时不该把连续天数清零。
     */
    int calcStreak(List<LocalDate> datesDesc, LocalDate today) {
        if (datesDesc == null || datesDesc.isEmpty()) {
            return 0;
        }
        LocalDate cursor = datesDesc.get(0);
        // 第一条既不是今天也不是昨天，说明已经断签
        if (!cursor.equals(today) && !cursor.equals(today.minusDays(1))) {
            return 0;
        }

        int streak = 1;
        for (int i = 1; i < datesDesc.size(); i++) {
            LocalDate prev = datesDesc.get(i);
            // 相邻两天相差 1 天才算连续；相差 >1 说明中间断了
            if (ChronoUnit.DAYS.between(prev, cursor) == 1) {
                streak++;
                cursor = prev;
            } else {
                break;
            }
        }
        return streak;
    }

    /**
     * 每个量表的最近一次结果。
     *
     * <p>只取做过的量表；一个都没做过时返回空列表，前端显示引导入口。
     */
    private List<DashboardVO.LatestAssessment> latestAssessments(Long userId) {
        List<String> codes = assessmentMapper.selectDistinctScaleCodes(userId);
        if (codes.isEmpty()) {
            // IN () 是非法 SQL，必须提前返回
            return List.of();
        }
        List<AssessmentResult> results = assessmentMapper.selectLatestPerScale(userId, codes);

        List<DashboardVO.LatestAssessment> list = new ArrayList<>();
        for (AssessmentResult r : results) {
            ScaleDefinition s = assessmentMapper.selectScaleByCode(r.getScaleCode());
            DashboardVO.LatestAssessment a = new DashboardVO.LatestAssessment();
            a.setScaleCode(r.getScaleCode());
            a.setScaleName(s == null ? r.getScaleCode() : s.getName());
            a.setLevelCode(r.getLevelCode());
            a.setLevelLabel(r.getLevelLabel());
            a.setTotalScore(r.getTotalScore());
            a.setDate(r.getCreatedAt() == null ? null : r.getCreatedAt().toLocalDate().toString());
            a.setMental(s != null && "MENTAL".equals(s.getCategory()));
            list.add(a);
        }
        // 心理健康类排前面：那才是需要定期看的东西，人格类看过一次就够了
        list.sort((x, y) -> Boolean.compare(
                Boolean.TRUE.equals(y.getMental()), Boolean.TRUE.equals(x.getMental())));
        return list;
    }

    // MyBatis 返回的是 LinkedHashMap，数值类型可能是 Long / Integer / BigDecimal，
    // 直接强转会 ClassCastException，统一走转换

    private Long toLong(Object o) {
        return o instanceof Number n ? n.longValue() : null;
    }

    private Integer toInt(Object o) {
        return o instanceof Number n ? n.intValue() : 0;
    }

    private String toStr(Object o) {
        return o == null ? null : String.valueOf(o);
    }
}
