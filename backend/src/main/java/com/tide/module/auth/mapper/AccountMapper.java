package com.tide.module.auth.mapper;

import com.tide.module.auth.entity.UserIdentity;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * 账号安全相关 SQL（FR-04/05/07/08/51/57）。
 *
 * <p>这里用注解而不是 XML：语句都是单表、无动态片段，
 * 放进 XML 只是多一个文件、多一次跳转。有 {@code <if>} 的查询仍应回 XML。
 */
@Mapper
public interface AccountMapper {

    // ---------------- FR-04 实名 ----------------

    @Select("""
            SELECT id, user_id, real_name_enc, id_card_enc, birth_date, verify_status,
                   verify_at, reject_reason, fail_count, locked_until
            FROM user_identity
            WHERE user_id = #{userId} AND deleted = 0
            """)
    UserIdentity selectIdentity(@Param("userId") Long userId);

    @Select("""
            SELECT user_id FROM user_identity
            WHERE id_card_enc = #{idCardHash} AND deleted = 0 AND user_id <> #{userId}
            LIMIT 1
            """)
    Long selectOtherUserByIdCard(@Param("idCardHash") String idCardHash,
                                 @Param("userId") Long userId);

    @Insert("""
            INSERT INTO user_identity
                (user_id, real_name_enc, id_card_enc, birth_date, verify_status,
                 verify_at, fail_count, locked_until, created_at, updated_at)
            VALUES (#{userId}, #{realName}, #{idCardHash}, #{birthDate}, #{status},
                    #{verifyAt}, #{failCount}, #{lockedUntil}, NOW(3), NOW(3))
            ON DUPLICATE KEY UPDATE
                real_name_enc = VALUES(real_name_enc),
                id_card_enc   = VALUES(id_card_enc),
                birth_date    = VALUES(birth_date),
                verify_status = VALUES(verify_status),
                verify_at     = VALUES(verify_at),
                fail_count    = VALUES(fail_count),
                locked_until  = VALUES(locked_until)
            """)
    int upsertIdentity(@Param("userId") Long userId,
                       @Param("realName") String realName,
                       @Param("idCardHash") String idCardHash,
                       @Param("birthDate") LocalDate birthDate,
                       @Param("status") String status,
                       @Param("verifyAt") LocalDateTime verifyAt,
                       @Param("failCount") int failCount,
                       @Param("lockedUntil") LocalDateTime lockedUntil);

    /**
     * 校验失败只累计次数，<b>不保存任何证件信息</b>。
     *
     * <p>失败的一次提交同样含真实身份证号。如果这里顺手 upsert，
     * 等于「校验没通过也把身份证存了」，与「不采集非必要信息」的原则冲突。
     */
    @Insert("""
            INSERT INTO user_identity (user_id, verify_status, fail_count, locked_until,
                                       created_at, updated_at)
            VALUES (#{userId}, 'FAILED', #{failCount}, #{lockedUntil}, NOW(3), NOW(3))
            ON DUPLICATE KEY UPDATE
                verify_status = 'FAILED',
                fail_count    = #{failCount},
                locked_until  = #{lockedUntil}
            """)
    int bumpIdentityFail(@Param("userId") Long userId,
                         @Param("failCount") int failCount,
                         @Param("lockedUntil") LocalDateTime lockedUntil);

    // ---------------- FR-07 知情同意 ----------------

    @Insert("""
            INSERT INTO consent_record
                (user_id, consent_type, version_no, agreed, guardian_name,
                 guardian_phone, ip, user_agent, created_at)
            VALUES (#{userId}, #{type}, #{version}, 1, #{guardianName},
                    #{guardianPhone}, #{ip}, #{userAgent}, NOW(3))
            """)
    int insertConsent(@Param("userId") Long userId,
                      @Param("type") String type,
                      @Param("version") String version,
                      @Param("guardianName") String guardianName,
                      @Param("guardianPhone") String guardianPhone,
                      @Param("ip") String ip,
                      @Param("userAgent") String userAgent);

    @Select("""
            SELECT id, consent_type, version_no, guardian_phone, ip, created_at
            FROM consent_record
            WHERE user_id = #{userId}
            ORDER BY created_at DESC
            LIMIT 100
            """)
    List<Map<String, Object>> selectConsents(@Param("userId") Long userId);

    @Select("""
            SELECT version_no FROM consent_record
            WHERE user_id = #{userId} AND consent_type = #{type}
            ORDER BY created_at DESC LIMIT 1
            """)
    String selectLatestConsent(@Param("userId") Long userId, @Param("type") String type);

    /** 未成年：先写一条待确认记录，监护人点链接后才置 agreed=1 */
    @Insert("""
            INSERT INTO consent_record
                (user_id, consent_type, version_no, agreed, guardian_phone,
                 confirm_token, created_at)
            VALUES (#{userId}, 'GUARDIAN', #{version}, 0, #{guardianPhone},
                    #{token}, NOW(3))
            """)
    int insertGuardianRequest(@Param("userId") Long userId,
                              @Param("version") String version,
                              @Param("guardianPhone") String guardianPhone,
                              @Param("token") String token);

    @Select("""
            SELECT id, user_id, guardian_phone, created_at FROM consent_record
            WHERE confirm_token = #{token} AND agreed = 0
              AND created_at > DATE_SUB(NOW(3), INTERVAL 3 DAY)
            LIMIT 1
            """)
    Map<String, Object> selectGuardianByToken(@Param("token") String token);

    @Update("""
            UPDATE consent_record
            SET agreed = 1, confirmed_at = NOW(3),
                guardian_phone = #{guardianPhone}
            WHERE confirm_token = #{token} AND agreed = 0
            """)
    int confirmGuardian(@Param("token") String token,
                        @Param("guardianPhone") String guardianPhone);

    // ---------------- FR-05 / FR-51 密码历史 ----------------

    @Insert("""
            INSERT INTO password_history (user_id, password_hash, created_at)
            VALUES (#{userId}, #{hash}, NOW(3))
            """)
    int insertPasswordHistory(@Param("userId") Long userId, @Param("hash") String hash);

    @Select("""
            SELECT password_hash FROM password_history
            WHERE user_id = #{userId}
            ORDER BY created_at DESC
            LIMIT #{limit}
            """)
    List<String> selectRecentPasswords(@Param("userId") Long userId, @Param("limit") int limit);

    // ---------------- FR-57 登录设备 ----------------

    @Insert("""
            INSERT INTO login_device
                (user_id, device_name, device_finger, ip, last_active, revoked, created_at)
            VALUES (#{userId}, #{deviceName}, #{finger}, #{ip}, NOW(3), 0, NOW(3))
            """)
    int insertDevice(@Param("userId") Long userId,
                     @Param("deviceName") String deviceName,
                     @Param("finger") String finger,
                     @Param("ip") String ip);

    @Select("""
            SELECT id, device_name, ip, last_active, revoked
            FROM login_device
            WHERE user_id = #{userId}
            ORDER BY last_active DESC
            LIMIT 20
            """)
    List<Map<String, Object>> selectDevices(@Param("userId") Long userId);

    /** 强制下线：revoked 置 1。真正的「踢人」靠令牌黑名单，此处只留痕与展示 */
    @Update("""
            UPDATE login_device SET revoked = 1
            WHERE user_id = #{userId} AND id = #{id}
            """)
    int revokeDevice(@Param("userId") Long userId, @Param("id") Long id);

    @Update("""
            UPDATE login_device SET revoked = 1
            WHERE user_id = #{userId} AND id <> #{keepId}
            """)
    int revokeOthers(@Param("userId") Long userId, @Param("keepId") Long keepId);

    // ---------------- FR-08 导出与注销 ----------------

    @Insert("""
            INSERT INTO data_export_request (user_id, state, file_name, file_size, created_at)
            VALUES (#{userId}, 'DONE', #{fileName}, #{fileSize}, NOW(3))
            """)
    int insertExport(@Param("userId") Long userId,
                     @Param("fileName") String fileName,
                     @Param("fileSize") long fileSize);

    @Select("""
            SELECT id, file_name, file_size, created_at FROM data_export_request
            WHERE user_id = #{userId} ORDER BY created_at DESC LIMIT 20
            """)
    List<Map<String, Object>> selectExports(@Param("userId") Long userId);

    @Insert("""
            INSERT INTO account_deletion_request (user_id, reason, state, purge_at, created_at)
            VALUES (#{userId}, #{reason}, 'PENDING', DATE_ADD(NOW(3), INTERVAL 30 DAY), NOW(3))
            ON DUPLICATE KEY UPDATE reason = VALUES(reason), state = 'PENDING',
                purge_at = DATE_ADD(NOW(3), INTERVAL 30 DAY)
            """)
    int upsertDeletion(@Param("userId") Long userId, @Param("reason") String reason);

    @Select("""
            SELECT id, reason, state, purge_at, created_at FROM account_deletion_request
            WHERE user_id = #{userId}
            """)
    Map<String, Object> selectDeletion(@Param("userId") Long userId);

    @Update("""
            UPDATE account_deletion_request SET state = 'CANCELLED' WHERE user_id = #{userId}
            """)
    int cancelDeletion(@Param("userId") Long userId);

    /** 注销：软删 + 状态置 CLOSED，登录会被 status 检查挡住 */
    @Update("""
            UPDATE user SET status = 'CLOSED', deleted = 1, updated_at = NOW(3)
            WHERE id = #{userId} AND deleted = 0
            """)
    int softDeleteUser(@Param("userId") Long userId);

    /** 30 天到期后物理删除账号主体；业务表由各自的 purge 语义处理 */
    @Update("""
            DELETE FROM user WHERE id = #{userId}
            """)
    int purgeUser(@Param("userId") Long userId);
}
