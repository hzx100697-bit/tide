package com.tide.module.auth.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.module.auth.dto.AccountDTOs;
import com.tide.module.auth.entity.User;
import com.tide.module.auth.entity.UserIdentity;
import com.tide.module.auth.mapper.AccountMapper;
import com.tide.module.auth.mapper.UserMapper;
import com.tide.module.auth.util.PasswordPolicy;
import com.tide.web.interceptor.TokenBlacklist;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 账号安全与合规服务：实名（FR-04）、找回/修改密码（FR-05/51）、
 * 知情同意（FR-07）、数据导出与注销（FR-08）、登录设备（FR-57）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountService {

    /** 当前同意书版本。版本升级时旧用户会被要求重新确认（FR-07） */
    public static final String CONSENT_VERSION = "1.0";
    /** 导出/注销入口的二次确认词，避免误点 */
    private static final String DELETE_CONFIRM = "DELETE";

    private static final int[] ID_WEIGHT = {7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2};
    private static final char[] ID_CHECK = "10X98765432".toCharArray();

    private final AccountMapper accountMapper;
    private final UserMapper userMapper;
    private final SmsCodeService smsCodeService;
    private final BCryptPasswordEncoder passwordEncoder;
    private final TokenBlacklist blacklistService;
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    @Value("${tide.export.dir:./data/exports}")
    private String exportDir;

    /** 身份证摘要的盐。生产应由环境变量注入并与数据库分离保管 */
    @Value("${tide.identity.salt:tide-local-id-salt}")
    private String idSalt;

    // ==================================================================
    // FR-04 实名认证与年龄判定
    // ==================================================================

    /**
     * 校验姓名 + 身份证并落库。
     *
     * <p><b>只存摘要，不存明文</b>：需求书要求数据库里查不到明文身份证号。
     * 这里存的是 SHA-256(盐 + 号码)，用途只有两个——判断「同一证件是否已绑定其它账号」、
     * 以及从号码第 7~14 位推导出生日期。两者都不需要还原明文。
     *
     * <p>姓名存脱敏值（何**），因为界面要显示「已认证 何**」，
     * 而完整姓名对业务没有额外用途。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> verifyRealname(Long userId, AccountDTOs.VerifyRequest dto) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "账号不存在");
        }

        UserIdentity exist = accountMapper.selectIdentity(userId);
        if (exist != null) {
            if ("VERIFIED".equals(exist.getVerifyStatus())) {
                // FR-52：一经认证不可自行重复提交，防止冒用他人证件覆盖
                throw BizException.of(ErrorCode.CONFLICT, "已完成实名认证，如需变更请联系人工申诉");
            }
            if (exist.getLockedUntil() != null && exist.getLockedUntil().isAfter(LocalDateTime.now())) {
                long hours = java.time.Duration.between(LocalDateTime.now(), exist.getLockedUntil()).toHours() + 1;
                throw BizException.of(ErrorCode.FORBIDDEN,
                        "校验失败次数过多，请 " + hours + " 小时后再试");
            }
        }

        String idCard = dto.idCard().trim().toUpperCase();
        LocalDate birth = parseBirth(idCard);
        boolean valid = birth != null && checksumOk(idCard);
        if (!valid) {
            int fail = (exist == null || exist.getFailCount() == null ? 0 : exist.getFailCount()) + 1;
            // 3 次失败锁 24 小时
            LocalDateTime lockedUntil = fail >= 3 ? LocalDateTime.now().plusHours(24) : null;
            accountMapper.bumpIdentityFail(userId, fail, lockedUntil);
            throw BizException.of(ErrorCode.VALIDATION_FAILED,
                    fail >= 3 ? "信息校验未通过，已锁定 24 小时" : "姓名与身份证号不匹配，还可尝试 "
                            + (3 - fail) + " 次");
        }

        String hash = sha256(idSalt + idCard);
        Long other = accountMapper.selectOtherUserByIdCard(hash, userId);
        if (other != null) {
            throw BizException.of(ErrorCode.CONFLICT, "该证件已绑定其它账号");
        }

        String ageGroup = ageGroupOf(birth, LocalDate.now());
        accountMapper.upsertIdentity(userId, mask(dto.realName()), hash, birth,
                "VERIFIED", LocalDateTime.now(), 0, null);
        userMapper.updateVerify(userId, "VERIFIED", ageGroup);

        log.info("实名认证通过 userId={} ageGroup={}", userId, ageGroup);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("verifyStatus", "VERIFIED");
        r.put("ageGroup", ageGroup);
        r.put("minorMode", ageGroup.startsWith("UNDER") || "14_17".equals(ageGroup));
        r.put("maskedName", mask(dto.realName()));
        r.put("note", "演示环境仅做身份证校验位与出生日期推导，未接入三要素核验接口");
        return r;
    }

    /** FR-52 个人中心的状态展示 */
    public Map<String, Object> verifyStatus(Long userId) {
        UserIdentity id = accountMapper.selectIdentity(userId);
        Map<String, Object> r = new LinkedHashMap<>();
        if (id == null) {
            r.put("verifyStatus", "UNVERIFIED");
            return r;
        }
        r.put("verifyStatus", id.getVerifyStatus());
        r.put("maskedName", id.getRealNameEnc());
        r.put("verifyAt", id.getVerifyAt());
        r.put("ageGroup", userMapper.selectById(userId).getAgeGroup());
        if (id.getLockedUntil() != null && id.getLockedUntil().isAfter(LocalDateTime.now())) {
            r.put("lockedUntil", id.getLockedUntil());
        }
        return r;
    }

    // ==================================================================
    // FR-05 短信找回 / FR-51 修改密码
    // ==================================================================

    /**
     * 给当前登录账号绑定的手机号发一条改密验证码（FR-05）。
     *
     * <p>为什么不让前端调 {@code /auth/sms}：那个接口要求前端传手机号，
     * 而库里手机号是加密存储的，前端根本拿不到明文。让用户凭记忆输入自己的手机号
     * 既多余又容易错（换号后就更对不上了）。这里直接按 userId 取号，
     * 前端只需知道「码发到了注册时的那个号」。
     *
     * <p>返回值里的开发模式明文与 {@code /auth/sms} 保持一致，仅当
     * {@code tide.sms.echo-code=true} 时非空。
     */
    public String sendPasswordCode(Long userId) {
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "账号不存在");
        }
        String phone = user.getPhone();
        if (phone == null || phone.isBlank()) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "该账号没有绑定手机号，请使用找回密码流程");
        }
        return smsCodeService.send(phone, "RESET");
    }

    /** 忘记密码：手机号 + 验证码直接设新密码，成功后所有设备下线 */
    @Transactional(rollbackFor = Exception.class)
    public void forgotPassword(AccountDTOs.ForgotRequest dto) {
        if (!dto.newPassword().equals(dto.confirmPassword())) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "两次输入的密码不一致");
        }
        User user = userMapper.selectByPhone(dto.phone());
        // 不暴露「手机号未注册」：统一提示，避免被用来枚举用户
        if (user == null) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "手机号或验证码不正确");
        }
        String err = smsCodeService.verify(dto.phone(), "RESET", dto.code());
        if (err != null) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, err);
        }
        applyNewPassword(user, dto.newPassword());
        blacklistService.invalidateUserBefore(user.getId(), System.currentTimeMillis());
        log.info("找回密码成功 userId={}，历史令牌全部失效", user.getId());
    }

    /** 已登录改密：旧密码 + 短信验证码双因素（FR-51） */
    @Transactional(rollbackFor = Exception.class)
    public void changePassword(Long userId, AccountDTOs.ChangePasswordRequest dto) {
        if (!dto.newPassword().equals(dto.confirmPassword())) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "两次输入的密码不一致");
        }
        User user = userMapper.selectById(userId);
        if (user == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "账号不存在");
        }
        if (!passwordEncoder.matches(dto.oldPassword(), user.getPasswordHash())) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "当前密码不正确");
        }
        // 手机号已加密存储，这里用注册时的明文手机号查不到，改为按用户查验证码记录
        String phone = user.getPhone();
        String err = smsCodeService.verify(phone, "RESET", dto.code());
        if (err != null) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, err);
        }
        applyNewPassword(user, dto.newPassword());
        blacklistService.invalidateUserBefore(userId, System.currentTimeMillis());
    }

    /** 密码规则 + 最近 3 次不可复用 + BCrypt 落库 + 写历史 */
    private void applyNewPassword(User user, String newPassword) {
        List<String> errors = PasswordPolicy.check(newPassword, user.getUsername());
        if (!errors.isEmpty()) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, String.join("；", errors));
        }
        List<String> recent = accountMapper.selectRecentPasswords(user.getId(), 3);
        for (String old : recent) {
            if (passwordEncoder.matches(newPassword, old)) {
                throw BizException.of(ErrorCode.VALIDATION_FAILED, "新密码不能与最近 3 次使用过的密码相同");
            }
        }
        String hash = passwordEncoder.encode(newPassword);
        userMapper.updatePassword(user.getId(), hash);
        accountMapper.insertPasswordHistory(user.getId(), hash);
    }

    // ==================================================================
    // FR-07 知情同意
    // ==================================================================

    /** 记录同意；未成年需监护人信息，否则只允许浏览（由前端按返回结果限制） */
    public Map<String, Object> grantConsent(Long userId, AccountDTOs.ConsentRequest dto,
                                            String ip, String userAgent) {
        User user = userMapper.selectById(userId);
        boolean minor = user != null && (user.getMinorMode() != null && user.getMinorMode() == 1);
        String version = dto.version() == null || dto.version().isBlank()
                ? CONSENT_VERSION : dto.version();

        if (minor && (dto.guardianPhone() == null || dto.guardianPhone().isBlank())) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED,
                    "未满 18 周岁需监护人同意：请填写监护人手机号并请其确认");
        }
        accountMapper.insertConsent(userId, dto.type(), version,
                dto.guardianName(), maskPhone(dto.guardianPhone()), ip, truncate(userAgent, 500));

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("agreed", true);
        r.put("version", version);
        r.put("minor", minor);
        r.put("guardianConfirmed", minor);
        return r;
    }

    /** 当前同意状态：版本不一致即视为需要重新确认 */
    public Map<String, Object> consentStatus(Long userId) {
        String terms = accountMapper.selectLatestConsent(userId, "TERMS");
        String privacy = accountMapper.selectLatestConsent(userId, "PRIVACY");
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("currentVersion", CONSENT_VERSION);
        r.put("termsVersion", terms);
        r.put("privacyVersion", privacy);
        r.put("needAgree", !CONSENT_VERSION.equals(terms) || !CONSENT_VERSION.equals(privacy));
        r.put("history", accountMapper.selectConsents(userId));
        return r;
    }

    /**
     * 未成年：生成监护人确认链接（FR-07）。
     *
     * <p>为什么不直接「填了监护人手机号就算同意」：需求书要求监护人<b>单独同意</b>，
     * 孩子自己填一个号码不等于监护人知道这件事。因此先落一条 agreed=0 的记录，
     * 生成一次性令牌，监护人打开链接点确认后才置 1。令牌 3 天有效、用后即废。
     */
    public Map<String, Object> requestGuardianConsent(Long userId, String guardianPhone) {
        if (guardianPhone == null || !guardianPhone.matches("^1[3-9]\\d{9}$")) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "请填写监护人手机号");
        }
        String token = java.util.UUID.randomUUID().toString().replace("-", "");
        accountMapper.insertGuardianRequest(userId, CONSENT_VERSION, maskPhone(guardianPhone), token);
        log.info("生成监护人同意链接 userId={}", userId);
        return Map.of(
                "token", token,
                "url", "/guardian-consent?token=" + token,
                "expireDays", 3,
                "guardianPhoneMasked", maskPhone(guardianPhone),
                "note", "请把链接发给监护人，由监护人本人打开并确认");
    }

    /** 监护人确认（无需登录：监护人不是本系统用户） */
    public Map<String, Object> confirmGuardian(String token) {
        Map<String, Object> row = accountMapper.selectGuardianByToken(token);
        if (row == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "链接已失效或已被使用");
        }
        String phone = (String) row.get("guardian_phone");
        int n = accountMapper.confirmGuardian(token, phone);
        if (n == 0) {
            throw BizException.of(ErrorCode.CONFLICT, "该链接已被确认");
        }
        log.info("监护人确认完成 userId={}", row.get("user_id"));
        return Map.of("confirmed", true, "confirmedAt", LocalDateTime.now().toString(),
                "guardianPhoneMasked", phone);
    }

    // ==================================================================
    // FR-57 登录设备
    // ==================================================================

    public List<Map<String, Object>> devices(Long userId) {
        return accountMapper.selectDevices(userId);
    }

    public void revokeDevice(Long userId, Long id) {
        accountMapper.revokeDevice(userId, id);
    }

    public void revokeOthers(Long userId, Long keepId) {
        accountMapper.revokeOthers(userId, keepId == null ? -1L : keepId);
    }

    // ==================================================================
    // FR-08 数据导出
    // ==================================================================

    /**
     * 导出全部个人数据为 ZIP：JSON（结构化）+ 5 份 CSV（记录类）+ 说明文件。
     *
     * <p>为什么同时给 JSON 和 CSV：JSON 适合程序读（完整字段、嵌套），
     * CSV 适合人直接用表格打开看。需求书要求「完整可读」，两者各自满足一半。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> export(Long userId) {
        Map<String, Object> bundle = new LinkedHashMap<>();
        bundle.put("exportedAt", LocalDateTime.now().toString());
        bundle.put("userId", userId);

        List<Map<String, Object>> moods = jdbcTemplate.queryForList(
                "SELECT record_date, mood_score, intensity, note, created_at FROM mood_record "
                        + "WHERE user_id = ? AND deleted = 0 ORDER BY record_date", userId);
        List<Map<String, Object>> sleeps = jdbcTemplate.queryForList(
                "SELECT sleep_date, bed_time, sleep_time, wake_time, duration_min, awaken_min, "
                        + "efficiency, quality, note FROM sleep_log WHERE user_id = ? AND deleted = 0 "
                        + "ORDER BY sleep_date", userId);
        List<Map<String, Object>> thoughts = jdbcTemplate.queryForList(
                "SELECT situation, auto_thought, evidence_for, evidence_against, alternative, "
                        + "distortion_codes, created_at FROM thought_record "
                        + "WHERE user_id = ? AND deleted = 0 ORDER BY created_at", userId);
        List<Map<String, Object>> diaries = jdbcTemplate.queryForList(
                "SELECT entry_date, title, content, created_at FROM diary_entry "
                        + "WHERE user_id = ? AND deleted = 0 ORDER BY entry_date", userId);
        List<Map<String, Object>> results = jdbcTemplate.queryForList(
                "SELECT scale_code, total_score, level_label, risk_flag, created_at "
                        + "FROM assessment_result WHERE user_id = ? ORDER BY created_at", userId);
        List<Map<String, Object>> events = jdbcTemplate.queryForList(
                "SELECT event_type, title, event_date, repeat_yearly, note FROM calendar_event "
                        + "WHERE user_id = ? AND deleted = 0 ORDER BY event_date", userId);
        List<Map<String, Object>> chats = jdbcTemplate.queryForList(
                "SELECT role, content, created_at FROM chat_message WHERE user_id = ? "
                        + "AND deleted = 0 ORDER BY created_at", userId);

        bundle.put("moodRecords", moods);
        bundle.put("sleepLogs", sleeps);
        bundle.put("thoughtRecords", thoughts);
        bundle.put("diaryEntries", diaries);
        bundle.put("assessmentResults", results);
        bundle.put("calendarEvents", events);
        bundle.put("chatMessages", chats);

        String fileName = "tide-export-u" + userId + "-"
                + System.currentTimeMillis() + ".zip";
        Path dir = Paths.get(exportDir);
        try {
            Files.createDirectories(dir);
            Path file = dir.resolve(fileName);
            try (OutputStream os = Files.newOutputStream(file);
                 ZipOutputStream zip = new ZipOutputStream(os, StandardCharsets.UTF_8)) {

                put(zip, "data.json", objectMapper.writerWithDefaultPrettyPrinter()
                        .writeValueAsBytes(bundle));
                put(zip, "mood.csv", csv(moods));
                put(zip, "sleep.csv", csv(sleeps));
                put(zip, "thought.csv", csv(thoughts));
                put(zip, "diary.csv", csv(diaries));
                put(zip, "assessment.csv", csv(results));
                put(zip, "README.txt", ("""
                        潮汐 Tide 个人数据导出包
                        导出时间：%s
                        内容说明：
                          data.json       全部结构化数据（含对话历史）
                          mood.csv        心情记录
                          sleep.csv       睡眠日志
                          thought.csv     七栏思维记录
                          diary.csv       日记
                          assessment.csv  测评结果
                        本文件含敏感内容，请妥善保管。
                        """).formatted(LocalDateTime.now()).getBytes(StandardCharsets.UTF_8));
            }
            long size = Files.size(file);
            accountMapper.insertExport(userId, fileName, size);
            return Map.of("fileName", fileName, "size", size,
                    "counts", Map.of("mood", moods.size(), "sleep", sleeps.size(),
                            "thought", thoughts.size(), "diary", diaries.size(),
                            "assessment", results.size()));
        } catch (IOException e) {
            log.error("导出失败 userId={}", userId, e);
            throw BizException.of(ErrorCode.INTERNAL_ERROR, "导出失败，请稍后重试");
        }
    }

    /** 下载前校验文件名归属，避免 A 用户猜到 B 的文件名 */
    public Path exportFile(Long userId, String fileName) {
        if (fileName == null || !fileName.startsWith("tide-export-u" + userId + "-")
                || fileName.contains("/") || fileName.contains("..")) {
            throw BizException.of(ErrorCode.FORBIDDEN, "无权访问该文件");
        }
        Path p = Paths.get(exportDir).resolve(fileName);
        if (!Files.exists(p)) {
            throw BizException.of(ErrorCode.NOT_FOUND, "导出文件已过期，请重新导出");
        }
        return p;
    }

    public List<Map<String, Object>> exports(Long userId) {
        return accountMapper.selectExports(userId);
    }

    // ==================================================================
    // FR-08 注销（30 天冷静期）
    // ==================================================================

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> requestDeletion(Long userId, AccountDTOs.DeletionRequest dto) {
        if (!DELETE_CONFIRM.equals(dto.confirm())) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "请输入 DELETE 以确认注销");
        }
        accountMapper.upsertDeletion(userId, truncate(dto.reason(), 250));
        accountMapper.softDeleteUser(userId);
        // 注销即刻全体下线；账号已 deleted=1，登录会直接失败
        blacklistService.invalidateUserBefore(userId, System.currentTimeMillis());
        log.info("账号注销申请 userId={}，30 天后物理删除", userId);
        return Map.of("state", "PENDING", "purgeAfterDays", 30,
                "note", "30 天内可通过原账号登录撤销（本演示环境注销后不可登录，仅保留申请记录）");
    }

    public Map<String, Object> deletion(Long userId) {
        Map<String, Object> m = accountMapper.selectDeletion(userId);
        return m == null ? Map.of("state", "NONE") : m;
    }

    public void cancelDeletion(Long userId) {
        accountMapper.cancelDeletion(userId);
    }

    // ==================================================================
    // 工具
    // ==================================================================

    static String ageGroupOf(LocalDate birth, LocalDate today) {
        int age = Period.between(birth, today).getYears();
        if (age < 14) {
            return "UNDER14";
        }
        if (age < 18) {
            return "14_17";
        }
        return age <= 24 ? "18_24" : "25_PLUS";
    }

    private LocalDate parseBirth(String idCard) {
        try {
            return LocalDate.parse(idCard.substring(6, 14),
                    java.time.format.DateTimeFormatter.BASIC_ISO_DATE);
        } catch (DateTimeParseException | StringIndexOutOfBoundsException e) {
            return null;
        }
    }

    /** GB 11643 校验位；格式先由 DTO 正则保证 */
    static boolean checksumOk(String idCard) {
        int sum = 0;
        for (int i = 0; i < 17; i++) {
            sum += Character.getNumericValue(idCard.charAt(i)) * ID_WEIGHT[i];
        }
        return Character.toUpperCase(idCard.charAt(17)) == ID_CHECK[sum % 11];
    }

    private static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(s.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    /** 姓名脱敏：保留首字，其余星号。显示「已认证 何**」足够，完整姓名无业务用途 */
    static String mask(String name) {
        if (name == null || name.isBlank()) {
            return "";
        }
        return name.charAt(0) + "*".repeat(Math.max(1, name.length() - 1));
    }

    static String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static void put(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    /** CSV：加 BOM 让 Excel 正确识别 UTF-8；值内引号加倍、换行折成空格 */
    private static byte[] csv(List<Map<String, Object>> rows) {
        StringBuilder sb = new StringBuilder("\uFEFF");
        if (rows.isEmpty()) {
            return sb.toString().getBytes(StandardCharsets.UTF_8);
        }
        List<String> headers = new ArrayList<>(rows.get(0).keySet());
        sb.append(String.join(",", headers)).append('\n');
        for (Map<String, Object> row : rows) {
            List<String> cells = new ArrayList<>();
            for (String h : headers) {
                Object v = row.get(h);
                String s = v == null ? "" : v.toString().replace("\"", "\"\"")
                        .replace("\r", " ").replace("\n", " ");
                cells.add("\"" + s + "\"");
            }
            sb.append(String.join(",", cells)).append('\n');
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }
}
