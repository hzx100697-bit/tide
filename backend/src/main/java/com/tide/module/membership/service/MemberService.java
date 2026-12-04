package com.tide.module.membership.service;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.module.membership.mapper.MemberMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 会员订阅：权益（FR-49）、校验与降级（FR-65）、订单（FR-66）、
 * 到期续费（FR-67）、学生认证（FR-68）。
 *
 * <p><b>价格永远在服务端算</b>。前端价签只是展示，下单时按认证状态重新定价——
 * 否则改一下请求体就能用学生价买成人套餐。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberService {

    /** 订单未支付的有效期。超过后需重新下单，避免长挂单与价格变动争议 */
    private static final int ORDER_TIMEOUT_MINUTES = 30;
    private static final int TRIAL_DAYS = 7;
    private static final int STUDENT_VALID_MONTHS = 12;

    private final MemberMapper mapper;
    private final VipQueryService vipQueryService;

    // ==================================================================
    // FR-49 套餐与权益
    // ==================================================================

    /**
     * 套餐列表：已认证学生看到学生价，否则看到常规价。
     *
     * <p>返回两组价格而不是只返回一组：界面上要能说清「你为什么看到这个价」，
     * 认证过期时也要能显示「已回落常规价」的原因。
     */
    public Map<String, Object> plans(Long userId) {
        List<Map<String, Object>> all = mapper.plans();
        boolean student = userId != null && studentActive(userId);
        Map<String, Object> monthly = all.stream()
                .filter(p -> "MONTHLY".equals(p.get("code"))).findFirst().orElse(null);
        Map<String, Object> yearly = all.stream()
                .filter(p -> "YEARLY".equals(p.get("code"))).findFirst().orElse(null);
        Map<String, Object> stuMonthly = all.stream()
                .filter(p -> "STUDENT_MONTHLY".equals(p.get("code"))).findFirst().orElse(null);
        Map<String, Object> stuYearly = all.stream()
                .filter(p -> "STUDENT_YEARLY".equals(p.get("code"))).findFirst().orElse(null);

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("regular", List.of(monthly, yearly));
        r.put("student", List.of(stuMonthly, stuYearly));
        r.put("studentVerified", student);
        r.put("currentPriceMode", student ? "STUDENT" : "REGULAR");
        r.put("note", student ? "已通过学生认证，下单按学生价计算"
                : "学生认证后可享学生价：月卡 ¥8、年卡 ¥96");
        return r;
    }

    public List<Map<String, Object>> features() {
        return mapper.features();
    }

    /** 会员状态。到期判定用数据库时间，不靠定时任务 */
    public Map<String, Object> status(Long userId) {
        boolean vip = vipQueryService.isVip(userId);
        Map<String, Object> m = mapper.latestMembership(userId);
        Map<String, Object> stu = mapper.student(userId);

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("vip", vip);
        r.put("endAt", m == null ? null : m.get("end_at"));
        r.put("source", m == null ? null : m.get("source"));
        r.put("trialUsed", mapper.trialUsed(userId) > 0);
        r.put("studentVerified", stu != null && "APPROVED".equals(stu.get("state"))
                && stu.get("expire_at") != null
                && ((java.sql.Timestamp) stu.get("expire_at")).toLocalDateTime().isAfter(LocalDateTime.now()));
        r.put("student", stu);
        if (!vip && m != null && m.get("end_at") != null) {
            r.put("downgraded", true);
            r.put("downgradeNote", "会员已到期。你的数据都还在：已上传壁纸保留但不可新增，"
                    + "已生成报告可继续查看，自定义配色超出 6 套的部分转为只读。");
        }
        return r;
    }

    // ==================================================================
    // FR-66 / FR-67 下单、支付、续费
    // ==================================================================

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createOrder(Long userId, String planCode) {
        Map<String, Object> plan = mapper.plan(planCode);
        if (plan == null) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "套餐不存在");
        }
        boolean student = studentActive(userId);
        boolean studentOnly = ((Number) plan.get("student_only")).intValue() == 1;
        if (studentOnly && !student) {
            throw BizException.of(ErrorCode.VERIFY_REQUIRED, "学生套餐需先完成学生认证");
        }

        // 已认证学生选常规套餐时，按对应学生价结算并说明原因
        int amount = ((Number) plan.get("price_cent")).intValue();
        String actualPlan = planCode;
        String priceMode = "REGULAR";
        if (student && !studentOnly) {
            String stuCode = "MONTHLY".equals(planCode) ? "STUDENT_MONTHLY" : "STUDENT_YEARLY";
            Map<String, Object> stuPlan = mapper.plan(stuCode);
            if (stuPlan != null) {
                amount = ((Number) stuPlan.get("price_cent")).intValue();
                actualPlan = stuCode;
                priceMode = "STUDENT";
            }
        }

        String orderNo = "T" + System.currentTimeMillis()
                + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        mapper.insertOrder(orderNo, userId, actualPlan, amount);

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("orderNo", orderNo);
        r.put("planCode", actualPlan);
        r.put("amountCent", amount);
        r.put("amountYuan", amount / 100.0);
        r.put("priceMode", priceMode);
        r.put("state", "PENDING");
        r.put("expireMinutes", ORDER_TIMEOUT_MINUTES);
        r.put("payMode", "DEMO");
        r.put("note", "演示模式：点击支付即置为已支付，不会发生真实扣款");
        return r;
    }

    /**
     * 模拟支付（FR-66）。
     *
     * <p>幂等的实现方式是「带状态条件的更新」：只有 PENDING 能变 PAID。
     * 重复调用第二次影响 0 行，直接返回当前状态，不会重复开通时长。
     * 真实支付接入后，回调处理复用同一段逻辑即可。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> pay(Long userId, String orderNo, String channel) {
        Map<String, Object> order = mapper.order(userId, orderNo);
        if (order == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "订单不存在");
        }
        if ("PAID".equals(order.get("state"))) {
            // 重复支付：幂等返回，不重复计时
            return Map.of("orderNo", orderNo, "state", "PAID", "idempotent", true,
                    "message", "该订单已支付，未重复开通");
        }
        if (!"PENDING".equals(order.get("state"))) {
            throw BizException.of(ErrorCode.ORDER_STATE_INVALID, "订单状态已变更");
        }
        LocalDateTime created = toLdt(order.get("created_at"));
        if (created.plusMinutes(ORDER_TIMEOUT_MINUTES).isBefore(LocalDateTime.now())) {
            throw BizException.of(ErrorCode.ORDER_STATE_INVALID, "订单已超时，请重新下单");
        }

        int n = mapper.markPaid(orderNo, channel == null ? "DEMO" : channel);
        if (n == 0) {
            // 并发回调：另一个请求已经处理，按幂等返回
            return Map.of("orderNo", orderNo, "state", "PAID", "idempotent", true,
                    "message", "该订单已支付，未重复开通");
        }
        Map<String, Object> plan = mapper.plan((String) order.get("plan_code"));
        int days = plan == null ? 30 : ((Number) plan.get("duration_days")).intValue();
        LocalDateTime endAt = extend(userId, orderNo, days, "PURCHASE");

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("orderNo", orderNo);
        r.put("state", "PAID");
        r.put("endAt", endAt);
        r.put("days", days);
        r.put("message", "开通成功，到期时间 " + endAt.toLocalDate());
        return r;
    }

    public List<Map<String, Object>> orders(Long userId) {
        return mapper.orders(userId);
    }

    /**
     * 试用：每账号一次，7 天。立即生效（试用不该等到明天）。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> trial(Long userId) {
        if (mapper.trialUsed(userId) > 0) {
            throw BizException.of(ErrorCode.CONFLICT, "每个账号只能领取一次 7 天体验");
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime end = now.plusDays(TRIAL_DAYS);
        mapper.insertMembership(userId, null, now, end, "TRIAL");
        return Map.of("vip", true, "endAt", end, "days", TRIAL_DAYS,
                "note", "体验期不自动续费，到期后按免费额度使用");
    }

    /**
     * 顺延：在当前到期日基础上加，不清零剩余时长（FR-67）。
     *
     * <p>起算点取「到期日次日 00:00」而不是「当前时刻 + N 天」：
     * 需求书写的是「按自然日计算，开通当日不计」。
     * 若会员已过期，则从明天 00:00 起算。
     */
    private LocalDateTime extend(Long userId, String orderNo, int days, String source) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime maxEnd = mapper.maxEndAt(userId);
        LocalDateTime base = maxEnd != null && maxEnd.isAfter(now) ? maxEnd : now;
        LocalDateTime start = base.toLocalDate().plusDays(1).atStartOfDay();
        LocalDateTime end = start.plusDays(days);
        mapper.insertMembership(userId, orderNo, start, end, source);
        return end;
    }

    // ==================================================================
    // FR-68 学生认证
    // ==================================================================

    /** 认证是否仍在有效期：12 个月且未超过「预计毕业年份 + 1 年」 */
    public boolean studentActive(Long userId) {
        Map<String, Object> s = mapper.student(userId);
        if (s == null || !"APPROVED".equals(s.get("state")) || s.get("expire_at") == null) {
            return false;
        }
        LocalDateTime expire = toLdt(s.get("expire_at"));
        if (!expire.isAfter(LocalDateTime.now())) {
            return false;
        }
        int graduate = ((Number) s.get("graduate_year")).intValue();
        return LocalDate.now().getYear() <= graduate + 1;
    }

    public Map<String, Object> studentStatus(Long userId) {
        Map<String, Object> s = mapper.student(userId);
        if (s == null) {
            return Map.of("state", "NONE", "note", "尚未提交学生认证");
        }
        Map<String, Object> r = new LinkedHashMap<>(s);
        r.put("active", studentActive(userId));
        r.put("pricing", studentActive(userId) ? "STUDENT" : "REGULAR");
        if (!studentActive(userId)) {
            r.put("fallbackNote", "认证已失效，续费将按常规价计算；已购会员按原到期日走完，不追补差价");
        }
        return r;
    }

    /**
     * 提交学生认证。
     *
     * <p>三种方式：学信网验证码与教育邮箱在本演示环境直接通过（无法真实核验），
     * 人工通道保持 PENDING 等管理员审。这个取舍要写在返回体里，
     * 否则会让人误以为系统真的验证了学籍。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> verifyStudent(Long userId, Map<String, Object> body) {
        if (studentActive(userId)) {
            throw BizException.of(ErrorCode.CONFLICT, "学生认证仍在有效期内，无需重复提交");
        }
        String method = str(body.get("method"), "MANUAL").toUpperCase();
        if (!List.of("CHSI", "EDU_EMAIL", "MANUAL").contains(method)) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "认证方式不合法");
        }
        String school = str(body.get("school"), "");
        if (school.length() < 2) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "请填写院校名称");
        }
        String degree = str(body.get("degree"), "本科");
        if (!List.of("专科", "本科", "硕士", "博士").contains(degree)) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "学历层次应为 专科/本科/硕士/博士");
        }
        int enroll = intOf(body.get("enrollYear"), LocalDate.now().getYear());
        int graduate = intOf(body.get("graduateYear"), enroll + 4);
        if (graduate < enroll || graduate - enroll > 10) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "入学与毕业年份不合理");
        }
        if (LocalDate.now().getYear() > graduate + 1) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "已超过预计毕业年份一年，无法认证");
        }

        String studentNo = str(body.get("studentNo"), null);
        if (studentNo != null && !studentNo.isBlank()) {
            Long owner = mapper.studentNoOwner(school, studentNo, userId);
            if (owner != null) {
                throw BizException.of(ErrorCode.CONFLICT, "该院校与学号已被其他账号认证");
            }
        }
        String email = str(body.get("email"), null);
        if ("EDU_EMAIL".equals(method)) {
            if (email == null || !email.toLowerCase().endsWith(".edu.cn")) {
                throw BizException.of(ErrorCode.VALIDATION_FAILED, "教育邮箱须为 *.edu.cn 域名");
            }
        }

        boolean auto = !"MANUAL".equals(method);
        LocalDateTime now = LocalDateTime.now();
        String state = auto ? "APPROVED" : "PENDING";
        mapper.insertStudent(userId, method, school, degree, enroll, graduate, studentNo, email,
                str(body.get("evidence"), null), state,
                auto ? now : null,
                auto ? now.plusMonths(STUDENT_VALID_MONTHS) : null);

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("state", state);
        r.put("method", method);
        r.put("expireAt", auto ? now.plusMonths(STUDENT_VALID_MONTHS) : null);
        r.put("priceMode", auto ? "STUDENT" : "REGULAR");
        r.put("note", auto
                ? "已通过认证（演示环境未接入学信网与邮件核验，仅校验格式与字段）"
                : "已提交人工审核，1 个工作日内处理");
        return r;
    }

    // ==================================================================
    // 工具
    // ==================================================================

    private static LocalDateTime toLdt(Object v) {
        if (v == null) {
            return LocalDateTime.now();
        }
        if (v instanceof LocalDateTime ldt) {
            return ldt;
        }
        if (v instanceof java.sql.Timestamp ts) {
            return ts.toLocalDateTime();
        }
        return LocalDateTime.parse(v.toString().replace(" ", "T"));
    }

    private static String str(Object v, String def) {
        return v == null || v.toString().isBlank() ? def : v.toString();
    }

    private static int intOf(Object v, int def) {
        return v == null ? def : ((Number) v).intValue();
    }
}
