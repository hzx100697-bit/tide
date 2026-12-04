package com.tide.module.exercise.extra;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 行为激活（FR-22）、情景练习（FR-23）、安全计划（FR-39）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExerciseExtraService {

    private final ExerciseExtraMapper mapper;
    private final ObjectMapper objectMapper;

    // ==================================================================
    // FR-22 行为激活
    // ==================================================================

    public Map<String, Object> activities(Long userId) {
        List<Map<String, Object>> items = mapper.selectActivities(userId);
        Map<String, Object> stats = mapper.weekStats(userId);
        long total = stats == null || stats.get("total") == null ? 0 : ((Number) stats.get("total")).longValue();
        long done = stats == null || stats.get("done") == null ? 0 : ((Number) stats.get("done")).longValue();

        String advice = null;
        if (total >= 3 && done == 0) {
            // 需求书：连续未完成时提示降低难度。连续 0 完成比「没记录」更值得干预
            advice = "这周安排了 " + total + " 件事但一件都没完成。先降到难度 1：喝水、开窗、下楼走 10 分钟，"
                    + "完成一件比计划五件更有用。";
        } else if (total >= 3 && done * 2 < total) {
            advice = "完成率不到一半。把其中两件拆小一半再试，比如「打扫房间」改成「擦一次桌子」。";
        }

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("items", items);
        r.put("weekTotal", total);
        r.put("weekDone", done);
        r.put("advice", advice);
        r.put("library", ActivityLibrary.all());
        return r;
    }

    public Map<String, Object> createActivity(Long userId, Map<String, Object> body) {
        String title = str(body.get("title"));
        if (title == null || title.isBlank() || title.length() > 128) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "请填写活动名称（128 字以内）");
        }
        String type = str(body.get("type"));
        if (type == null || !List.of("PLEASURE", "MASTERY", "BOTH").contains(type)) {
            type = "PLEASURE";
        }
        int difficulty = body.get("difficulty") == null ? 2 : toInt(body.get("difficulty"));
        difficulty = Math.max(1, Math.min(5, difficulty));
        LocalDateTime plannedAt = parse(body.get("plannedAt"));
        Integer moodBefore = body.get("moodBefore") == null ? null : toInt(body.get("moodBefore"));

        mapper.insertActivity(userId, title, type, difficulty, plannedAt, moodBefore, str(body.get("note")));
        // 不能用 Map.of：hint 在低难度时为 null，Map.of 见 null 直接抛 NPE，
        // 表现为「难度 1~2 的活动一保存就 500」——而低难度恰恰是最常用的路径。
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("saved", true);
        r.put("hint", difficulty <= 2 ? null : "先从难度 1~2 开始，成功一次比计划得漂亮更重要");
        return r;
    }

    public void completeActivity(Long userId, Long id, Integer moodAfter) {
        if (mapper.completeActivity(userId, id, moodAfter) == 0) {
            throw BizException.of(ErrorCode.NOT_FOUND, "活动不存在");
        }
    }

    public void undoActivity(Long userId, Long id) {
        mapper.undoActivity(userId, id);
    }

    public void deleteActivity(Long userId, Long id) {
        mapper.deleteActivity(userId, id);
    }

    // ==================================================================
    // FR-23 情景练习
    // ==================================================================

    private static final String SCENARIO_NOTICE =
            "本功能为自助练习，不替代专业暴露治疗。涉及创伤经历请在专业指导下进行。";

    public Map<String, Object> scenarios(Long userId) {
        List<Map<String, Object>> items = mapper.selectScenarios(userId);
        // 按场景分组，组内按焦虑度（level 作为排序依据）升序
        Map<String, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> it : items) {
            grouped.computeIfAbsent((String) it.get("scenario"), k -> new java.util.ArrayList<>()).add(it);
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("groups", grouped.entrySet().stream().map(e -> Map.of(
                "scenario", e.getKey(),
                "steps", e.getValue(),
                "doneCount", e.getValue().stream().filter(x -> toInt(x.get("done")) == 1).count(),
                "suggestion", suggestion(e.getValue()))).toList());
        r.put("notice", SCENARIO_NOTICE);
        r.put("needAck", mapper.countUnacked(userId) > 0);
        return r;
    }

    /** 建议从焦虑度 30~40 的一级开始：太低没效果，太高会直接回避 */
    private String suggestion(List<Map<String, Object>> steps) {
        for (Map<String, Object> s : steps) {
            if (toInt(s.get("done")) == 1 || s.get("expect_anxiety") == null) {
                continue;
            }
            int v = ((Number) s.get("expect_anxiety")).intValue();
            if (v >= 30 && v <= 40) {
                return "下一步建议做焦虑度 " + v + " 的那一级：够得着，又确实有进展。";
            }
        }
        return "按焦虑度从低到高逐级尝试，一级完成后别急着跳两级。";
    }

    public Map<String, Object> createScenario(Long userId, Map<String, Object> body) {
        String scenario = str(body.get("scenario"));
        if (scenario == null || scenario.isBlank() || scenario.length() > 128) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "请填写情景名称（128 字以内）");
        }
        int level = body.get("level") == null ? 1 : toInt(body.get("level"));
        if (level < 1 || level > 10) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "层级应为 1~10");
        }
        Integer anxiety = body.get("expectAnxiety") == null ? null : toInt(body.get("expectAnxiety"));
        if (anxiety != null && (anxiety < 0 || anxiety > 100)) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "焦虑度应为 0~100");
        }
        LocalDate planDate = null;
        if (body.get("planDate") != null && !str(body.get("planDate")).isBlank()) {
            try {
                planDate = LocalDate.parse(str(body.get("planDate")));
            } catch (Exception e) {
                throw BizException.of(ErrorCode.VALIDATION_FAILED, "日期格式应为 yyyy-MM-dd");
            }
        }
        int ack = Boolean.TRUE.equals(body.get("ackNotice")) ? 1 : 0;
        mapper.insertScenario(userId, scenario, level, str(body.get("description")), anxiety, planDate, ack);
        return Map.of("saved", true, "notice", SCENARIO_NOTICE);
    }

    public void completeScenario(Long userId, Long id, Integer actualAnxiety) {
        if (actualAnxiety != null && (actualAnxiety < 0 || actualAnxiety > 100)) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "焦虑度应为 0~100");
        }
        if (mapper.completeScenario(userId, id, actualAnxiety) == 0) {
            throw BizException.of(ErrorCode.NOT_FOUND, "练习不存在");
        }
    }

    public void deleteScenario(Long userId, Long id) {
        mapper.deleteScenario(userId, id);
    }

    // ==================================================================
    // FR-39 安全计划
    // ==================================================================

    public Map<String, Object> safetyPlan(Long userId) {
        Map<String, Object> row = mapper.selectSafetyPlan(userId);
        if (row == null) {
            return Map.of("exists", false, "empty", true,
                    "prompt", "在状态平稳的时候先写好这份计划，等需要时就不用现想。");
        }
        Map<String, Object> r = new LinkedHashMap<>(row);
        r.put("exists", true);
        // trusted_people 存 JSON 字符串，读出来还原成数组，前端不用二次解析
        Object people = row.get("trusted_people");
        if (people != null) {
            try {
                r.put("trustedPeople", objectMapper.readValue(people.toString(), List.class));
            } catch (Exception e) {
                r.put("trustedPeople", List.of());
            }
        }
        r.put("minorScript", "如果你未满 18 岁，可以这样开口：「我最近状态不太好，"
                + "有些事想跟你说，但我不知道怎么讲。你能不能先听我说完？」");
        return r;
    }

    public Map<String, Object> saveSafetyPlan(Long userId, Map<String, Object> body) {
        String people = str(body.get("trustedPeople"));
        if (body.get("trustedPeople") instanceof List<?> list) {
            try {
                people = objectMapper.writeValueAsString(list);
            } catch (Exception e) {
                throw BizException.of(ErrorCode.VALIDATION_FAILED, "联系人格式不正确");
            }
        }
        mapper.upsertSafetyPlan(userId, clip(body.get("warningSigns")), clip(body.get("copingSkills")),
                clip(body.get("reasonsAlive")), people, clip(body.get("envSafety")));
        return Map.of("saved", true, "updatedAt", LocalDateTime.now().toString());
    }

    private static String clip(Object v) {
        String s = str(v);
        return s == null ? null : (s.length() > 1000 ? s.substring(0, 1000) : s);
    }

    private static LocalDateTime parse(Object v) {
        String s = str(v);
        if (s == null || s.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(s.replace(" ", "T"));
        } catch (Exception e) {
            return null;
        }
    }

    private static int toInt(Object v) {
        return v == null ? 0 : ((Number) v).intValue();
    }

    private static String str(Object v) {
        return v == null ? null : v.toString();
    }
}
