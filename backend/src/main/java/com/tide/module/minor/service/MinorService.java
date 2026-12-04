package com.tide.module.minor.service;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.module.minor.mapper.MinorMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 未成年人守护与家长监护（FR-43/44/45/53/54/55/56）。
 *
 * <p><b>本模块的核心取舍写在 FR-54</b>：家长只能看到「状态」不能看到「内容」。
 * 一旦家长能读到孩子写的字，孩子就会开始写家长想看的东西，
 * 真实情绪被隐藏，产品价值归零，风险反而更高。
 * 因此本类的 overview 只查分数、颜色、时长、睡眠时长，不碰任何文本字段。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MinorService {

    private static final int BIND_CODE_MINUTES = 10;
    private static final int MAX_GUARDIANS_PER_CHILD = 2;
    private static final int MAX_CHILDREN_PER_GUARDIAN = 3;
    private static final int HEARTBEAT_MAX_MINUTES = 5;
    private static final LocalTime CURFEW_START = LocalTime.of(22, 0);
    private static final LocalTime CURFEW_END = LocalTime.of(6, 0);

    private final MinorMapper mapper;

    /**
     * 绑定码：孩子端生成，家长端输入。
     *
     * <p>存内存而不是数据库：10 分钟生命周期、一次性、只在单实例内交换。
     * 为它建表并加清理任务不划算；代价是多实例部署时需粘性会话，已在 README 注明。
     */
    private final Map<String, BindCode> bindCodes = new ConcurrentHashMap<>();

    private record BindCode(Long childId, long expireAt) {
    }

    private final SecureRandom random = new SecureRandom();

    // ==================================================================
    // FR-43 / FR-45 状态与限制
    // ==================================================================

    public Map<String, Object> status(Long userId) {
        Map<String, Object> u = mapper.minorState(userId);
        boolean minor = u != null && ((Number) u.get("minor_mode")).intValue() == 1;
        LocalDate today = LocalDate.now();
        Map<String, Object> usage = mapper.usage(userId, today);
        int used = usage == null || usage.get("total_minutes") == null ? 0
                : ((Number) usage.get("total_minutes")).intValue();
        int limit = u == null || u.get("daily_limit_min") == null ? 40
                : ((Number) u.get("daily_limit_min")).intValue();

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("minorMode", minor);
        r.put("ageGroup", u == null ? "UNKNOWN" : u.get("age_group"));
        r.put("dailyLimitMin", limit);
        r.put("usedMin", used);
        r.put("remainingMin", Math.max(0, limit - used));
        r.put("curfew", isCurfew());
        r.put("curfewRange", "22:00—06:00");
        r.put("exemptions", List.of("SOS 即时安抚练习", "安全计划查看", "查看已保存的记录"));
        r.put("canWrite", minor ? canWrite(used, limit) : true);
        if (minor) {
            r.put("restrictions", List.of(
                    "不可使用职业测评（霍兰德、职业锚）",
                    "AI 对话进入分级模式：不讨论具体方法、药物与剂量",
                    "不可分享周报卡片",
                    "不可导出含完整内容的文件",
                    "不可开通会员（防止非理性消费）"));
            r.put("reason", !canWrite(used, limit)
                    ? (isCurfew() ? "现在是 22:00—06:00，先休息，明天再记。" : "今天的 40 分钟用完了，可以查看，不能再新增。")
                    : null);
        }
        return r;
    }

    /** 是否处于深夜时段。跨午夜区间不能用 isAfter/isBefore 直接与单点比较 */
    static boolean isCurfew(LocalTime now) {
        return now.isAfter(CURFEW_START) || now.isBefore(CURFEW_END);
    }

    private static boolean isCurfew() {
        return isCurfew(LocalTime.now());
    }

    private static boolean canWrite(int used, int limit) {
        return !isCurfew() && used < limit;
    }

    /**
     * 写操作的统一闸门。
     *
     * <p>为什么要后端判：前端提示可以被绕过，直接调接口就写进来了。
     * FR-45 明确要求「后端记录，防前端篡改」。
     */
    public void assertCanWrite(Long userId) {
        Map<String, Object> u = mapper.minorState(userId);
        if (u == null || ((Number) u.get("minor_mode")).intValue() != 1) {
            return;
        }
        int limit = u.get("daily_limit_min") == null ? 40
                : ((Number) u.get("daily_limit_min")).intValue();
        Map<String, Object> usage = mapper.usage(userId, LocalDate.now());
        int used = usage == null || usage.get("total_minutes") == null ? 0
                : ((Number) usage.get("total_minutes")).intValue();
        if (isCurfew()) {
            throw BizException.of(ErrorCode.TIME_RESTRICTED,
                    "现在是 22:00—06:00，属于休息时段。SOS 练习和安全计划仍可使用。");
        }
        if (used >= limit) {
            throw BizException.of(ErrorCode.TIME_RESTRICTED,
                    "今天已使用 " + used + " 分钟，达到上限。可以查看记录，明天再继续写。");
        }
    }

    /** 前端每分钟上报一次活跃时长。单次上限 5 分钟，防止一次报 999 分钟 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> heartbeat(Long userId, Integer minutes) {
        int m = minutes == null ? 1 : Math.max(1, Math.min(HEARTBEAT_MAX_MINUTES, minutes));
        boolean night = isCurfew();
        mapper.addUsage(userId, LocalDate.now(), m, night ? m : 0);
        Map<String, Object> s = status(userId);
        s.put("counted", m);
        return s;
    }

    /** 家长调整时长上限（20~120）。仅家长可调 */
    public Map<String, Object> setDailyLimit(Long guardianId, Long childId, int minutes) {
        requireActiveBinding(guardianId, childId);
        int m = Math.max(20, Math.min(120, minutes));
        mapper.updateDailyLimit(childId, m);
        return Map.of("childId", childId, "dailyLimitMin", m);
    }

    // ==================================================================
    // FR-53 家长绑定
    // ==================================================================

    /** 孩子端生成 6 位绑定码 */
    public Map<String, Object> createBindCode(Long childId) {
        Map<String, Object> u = mapper.minorState(childId);
        boolean minor = u != null && ((Number) u.get("minor_mode")).intValue() == 1;
        if (!minor) {
            throw BizException.of(ErrorCode.FORBIDDEN, "只有未成年人账号需要使用家长绑定");
        }
        if (mapper.countGuardians(childId) >= MAX_GUARDIANS_PER_CHILD) {
            throw BizException.of(ErrorCode.CONFLICT, "最多绑定 2 位家长");
        }
        String code = String.format("%06d", random.nextInt(1_000_000));
        bindCodes.put(code, new BindCode(childId, System.currentTimeMillis() + BIND_CODE_MINUTES * 60_000L));
        // 顺手清理过期码，避免 Map 无限增长
        bindCodes.entrySet().removeIf(e -> e.getValue().expireAt() < System.currentTimeMillis());
        return Map.of("code", code, "expireMinutes", BIND_CODE_MINUTES,
                "note", "把验证码给孩子家长，由家长在自己账号里输入。绑定前需要你确认。");
    }

    /** 家长端输入绑定码，创建待确认请求 */
    public Map<String, Object> requestBind(Long guardianId, String code, String relation) {
        if (code == null || !code.matches("^\\d{6}$")) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "请输入 6 位验证码");
        }
        BindCode bc = bindCodes.get(code);
        if (bc == null || bc.expireAt() < System.currentTimeMillis()) {
            throw BizException.of(ErrorCode.NOT_FOUND, "验证码无效或已过期，请让孩子重新生成");
        }
        Long childId = bc.childId();
        if (childId.equals(guardianId)) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "不能绑定自己");
        }
        if (mapper.countChildren(guardianId) >= MAX_CHILDREN_PER_GUARDIAN) {
            throw BizException.of(ErrorCode.CONFLICT, "一个家长最多绑定 3 个孩子");
        }
        Map<String, Object> exist = mapper.binding(guardianId, childId);
        if (exist != null && !"REVOKED".equals(exist.get("state"))) {
            throw BizException.of(ErrorCode.CONFLICT, "已存在绑定关系，请勿重复提交");
        }
        mapper.insertBinding(guardianId, childId, relation == null ? "家长" : relation);
        bindCodes.remove(code);
        return Map.of("state", "REQUESTED", "childId", childId,
                "note", "已发送绑定请求，需要孩子在自己账号里确认后才会生效");
    }

    /** 孩子确认绑定 */
    public Map<String, Object> confirmBind(Long childId, Long bindingId) {
        if (mapper.confirmBinding(bindingId, childId) == 0) {
            throw BizException.of(ErrorCode.NOT_FOUND, "待确认的绑定不存在");
        }
        return Map.of("state", "ACTIVE", "note", "绑定成功。家长只能看到状态，看不到你写的内容");
    }

    /** 任一方解绑，立即生效 */
    public void revoke(Long userId, Long bindingId) {
        if (mapper.revokeBinding(bindingId, userId) == 0) {
            throw BizException.of(ErrorCode.NOT_FOUND, "绑定不存在");
        }
    }

    public Map<String, Object> bindings(Long userId) {
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("children", mapper.children(userId));
        r.put("guardians", mapper.guardians(userId));
        r.put("viewLogs", mapper.viewLogs(userId));
        r.put("privacy", "家长可查看：使用时长、连续记录天数、心情分数与颜色、睡眠时长、是否有风险提示。"
                + "不可查看：思维记录、日记、对话原文、具体情绪标签、测评答案。");
        return r;
    }

    // ==================================================================
    // FR-54 家长查看概况
    // ==================================================================

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> overview(Long guardianId, Long childId, String ip) {
        requireActiveBinding(guardianId, childId);
        mapper.logView(guardianId, childId, "MOOD_TREND", ip);
        mapper.logView(guardianId, childId, "COMPLETION", ip);

        LocalDate to = LocalDate.now();
        LocalDate from = to.minusDays(6);

        List<Map<String, Object>> mood = mapper.moodTrend(childId, from, to);
        List<Map<String, Object>> colors = mapper.colorTrend(childId, from, to);
        Map<String, String> colorByDay = new LinkedHashMap<>();
        for (Map<String, Object> c : colors) {
            colorByDay.putIfAbsent(c.get("d").toString(), (String) c.get("hex"));
        }
        List<Map<String, Object>> trend = new ArrayList<>();
        double sum = 0;
        for (Map<String, Object> m : mood) {
            double score = ((Number) m.get("score")).doubleValue();
            sum += score;
            Map<String, Object> cell = new LinkedHashMap<>();
            cell.put("date", m.get("d").toString());
            // 只给分数与颜色，不给情绪词
            cell.put("score", Math.round(score * 10) / 10.0);
            cell.put("color", colorByDay.get(m.get("d").toString()));
            trend.add(cell);
        }

        List<Map<String, Object>> sleep = mapper.sleepTrend(childId, from, to);
        List<Map<String, Object>> usage = mapper.usageRange(childId, from, to);
        int streak = streak(childId);
        int risk = mapper.riskCount(childId, from.atStartOfDay());

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("childId", childId);
        r.put("from", from.toString());
        r.put("to", to.toString());
        r.put("moodTrend", trend);
        r.put("avgMood", trend.isEmpty() ? null : Math.round(sum / trend.size() * 10) / 10.0);
        r.put("recordDays", trend.size());
        r.put("streak", streak);
        r.put("sleep", sleep);
        r.put("usage", usage);
        r.put("riskAlert", risk > 0);
        r.put("riskNote", risk > 0
                ? "系统检测到一次风险提示，已为用户展示求助资源。具体内容不向家长展示。"
                : null);
        r.put("privacy", "这里只显示状态与统计。孩子的日记、思维记录与对话内容不会展示给任何人。");
        return r;
    }

    /** 连续记录天数：只按有心情记录的日期算，避免把「打开过」当成「记录过」 */
    private int streak(Long childId) {
        LocalDate cursor = LocalDate.now();
        int count = 0;
        for (int i = 0; i < 400; i++) {
            if (!mapper.moodTrend(childId, cursor, cursor).isEmpty()) {
                count++;
                cursor = cursor.minusDays(1);
            } else if (i == 0) {
                // 今天还没记，从昨天开始数
                cursor = cursor.minusDays(1);
            } else {
                break;
            }
        }
        return count;
    }

    private void requireActiveBinding(Long guardianId, Long childId) {
        Map<String, Object> b = mapper.binding(guardianId, childId);
        if (b == null || !"ACTIVE".equals(b.get("state"))) {
            throw BizException.of(ErrorCode.FORBIDDEN, "未建立有效的监护绑定");
        }
    }

    // ==================================================================
    // FR-55 申诉
    // ==================================================================

    public Map<String, Object> submitAppeal(Long userId, Map<String, Object> body) {
        Map<String, Object> u = mapper.minorState(userId);
        String current = u == null ? "UNKNOWN" : (String) u.get("age_group");
        String claim = str(body.get("claimGroup"), "18_24");
        if (!List.of("14_17", "18_24", "25_PLUS").contains(claim)) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "申诉的目标分组不合法");
        }
        mapper.insertAppeal(userId, current, claim, str(body.get("evidence"), null));
        return Map.of("state", "PENDING", "promise", "3 个工作日内响应；涉及账号被错误限制的 24 小时内响应",
                "note", "证明材料请只上传必要部分，审核通过后 7 天内删除");
    }

    public List<Map<String, Object>> appeals(Long userId) {
        return mapper.appeals(userId);
    }

    public List<Map<String, Object>> pendingAppeals() {
        return mapper.pendingAppeals();
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> reviewAppeal(Long reviewerId, Long appealId, boolean approve, String note) {
        Map<String, Object> target = null;
        for (Map<String, Object> p : mapper.pendingAppeals()) {
            if (((Number) p.get("id")).longValue() == appealId) {
                target = p;
                break;
            }
        }
        if (target == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "申诉不存在或已处理");
        }
        String state = approve ? "APPROVED" : "REJECTED";
        if (mapper.reviewAppeal(appealId, state, reviewerId, note) == 0) {
            throw BizException.of(ErrorCode.CONFLICT, "该申诉已被处理");
        }
        if (approve) {
            String claim = (String) target.get("claim_group");
            boolean minor = "14_17".equals(claim) || "UNDER14".equals(claim);
            // 申诉只改年龄分组，不改实名材料；管理员需在线下核验后才点通过
            Long uid = ((Number) target.get("user_id")).longValue();
            mapper.applyAgeGroup(uid, claim, minor ? 1 : 0);
        }
        return Map.of("state", state, "reviewed", true);
    }

    private static String str(Object v, String def) {
        return v == null || v.toString().isBlank() ? def : v.toString();
    }
}
