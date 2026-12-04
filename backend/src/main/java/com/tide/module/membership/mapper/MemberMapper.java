package com.tide.module.membership.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/** 会员、订单、学生认证（FR-49/65/66/67/68）。 */
@Mapper
public interface MemberMapper {

    @Select("""
            SELECT code, name, price_cent, duration_days, student_only
            FROM vip_plan WHERE enabled = 1 ORDER BY student_only, duration_days
            """)
    List<Map<String, Object>> plans();

    @Select("""
            SELECT code, name, vip_only, free_limit, vip_limit, description
            FROM vip_feature ORDER BY id
            """)
    List<Map<String, Object>> features();

    @Select("""
            SELECT code, name, price_cent, duration_days, student_only
            FROM vip_plan WHERE code = #{code} AND enabled = 1
            """)
    Map<String, Object> plan(@Param("code") String code);

    /** 当前有效区间（可能有多条叠加记录，取最晚到期的那条） */
    @Select("""
            SELECT start_at, end_at, source, order_no FROM vip_membership
            WHERE user_id = #{userId} ORDER BY end_at DESC LIMIT 1
            """)
    Map<String, Object> latestMembership(@Param("userId") Long userId);

    @Select("""
            SELECT COALESCE(MAX(end_at), NOW(3)) FROM vip_membership WHERE user_id = #{userId}
            """)
    LocalDateTime maxEndAt(@Param("userId") Long userId);

    @Insert("""
            INSERT INTO vip_membership (user_id, order_no, start_at, end_at, source, created_at)
            VALUES (#{userId}, #{orderNo}, #{startAt}, #{endAt}, #{source}, NOW(3))
            """)
    int insertMembership(@Param("userId") Long userId,
                         @Param("orderNo") String orderNo,
                         @Param("startAt") LocalDateTime startAt,
                         @Param("endAt") LocalDateTime endAt,
                         @Param("source") String source);

    @Select("""
            SELECT COUNT(*) FROM vip_membership WHERE user_id = #{userId} AND source = 'TRIAL'
            """)
    int trialUsed(@Param("userId") Long userId);

    // ---------------- 订单 ----------------

    @Insert("""
            INSERT INTO vip_order (order_no, user_id, plan_code, amount_cent, state, created_at, updated_at)
            VALUES (#{orderNo}, #{userId}, #{planCode}, #{amountCent}, 'PENDING', NOW(3), NOW(3))
            """)
    int insertOrder(@Param("orderNo") String orderNo,
                    @Param("userId") Long userId,
                    @Param("planCode") String planCode,
                    @Param("amountCent") int amountCent);

    @Select("""
            SELECT order_no, plan_code, amount_cent, state, created_at, paid_at
            FROM vip_order WHERE order_no = #{orderNo} AND user_id = #{userId}
            """)
    Map<String, Object> order(@Param("userId") Long userId, @Param("orderNo") String orderNo);

    @Select("""
            SELECT order_no, plan_code, amount_cent, state, created_at, paid_at
            FROM vip_order WHERE user_id = #{userId} ORDER BY id DESC LIMIT 20
            """)
    List<Map<String, Object>> orders(@Param("userId") Long userId);

    /**
     * 幂等支付：只有 PENDING 才更新，返回受影响行数。
     *
     * <p>重复回调时第二次 update 影响 0 行，据此直接返回「已处理」，
     * 不会重复开通。这依赖的是数据库的行级条件更新，不是应用层判断——
     * 应用层「先查再改」在两个回调并发时会同时通过检查。
     */
    @Update("""
            UPDATE vip_order SET state = 'PAID', paid_at = NOW(3), channel = #{channel}
            WHERE order_no = #{orderNo} AND state = 'PENDING'
            """)
    int markPaid(@Param("orderNo") String orderNo, @Param("channel") String channel);

    // ---------------- 学生认证 ----------------

    @Select("""
            SELECT id, method, school, degree, enroll_year, graduate_year, student_no,
                   state, verify_at, expire_at, reject_reason
            FROM student_verification
            WHERE user_id = #{userId} ORDER BY id DESC LIMIT 1
            """)
    Map<String, Object> student(@Param("userId") Long userId);

    /**
     * 反滥用：同一「院校 + 学号」不能被两个账号认证。
     *
     * <p>状态取 APPROVED 与 PENDING 两种：如果只查 APPROVED，
     * 两个人同时提交同一个学号会都进审核队列，审核员看到两份都「合法」的申请，
     * 只能靠猜；先到的人反而可能被后批的那份覆盖。
     * 先到先占位，后来者当场被告知，比事后人工仲裁便宜得多。
     *
     * <p>REJECTED 不算占用——被驳回的人应该能改材料重交。
     */
    @Select("""
            SELECT user_id FROM student_verification
            WHERE school = #{school} AND student_no = #{studentNo}
              AND state IN ('APPROVED', 'PENDING')
              AND user_id <> #{userId} LIMIT 1
            """)
    Long studentNoOwner(@Param("school") String school,
                        @Param("studentNo") String studentNo,
                        @Param("userId") Long userId);

    @Insert("""
            INSERT INTO student_verification
                (user_id, method, school, degree, enroll_year, graduate_year, student_no,
                 email, evidence, state, verify_at, expire_at, created_at)
            VALUES (#{userId}, #{method}, #{school}, #{degree}, #{enrollYear}, #{graduateYear},
                    #{studentNo}, #{email}, #{evidence}, #{state}, #{verifyAt}, #{expireAt}, NOW(3))
            """)
    int insertStudent(@Param("userId") Long userId,
                      @Param("method") String method,
                      @Param("school") String school,
                      @Param("degree") String degree,
                      @Param("enrollYear") int enrollYear,
                      @Param("graduateYear") int graduateYear,
                      @Param("studentNo") String studentNo,
                      @Param("email") String email,
                      @Param("evidence") String evidence,
                      @Param("state") String state,
                      @Param("verifyAt") LocalDateTime verifyAt,
                      @Param("expireAt") LocalDateTime expireAt);
}
