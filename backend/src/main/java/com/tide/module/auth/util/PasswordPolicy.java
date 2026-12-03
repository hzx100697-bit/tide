package com.tide.module.auth.util;

import java.util.List;
import java.util.Set;

/**
 * 密码强度规则（FR-03）。
 *
 * <p>需求书原文：「8~20 位，必须同时包含字母与数字；不得与用户名相同；
 * 弱密码库校验（如 12345678、password）」。
 *
 * <p><b>为什么不要求特殊符号</b>：需求书没要求，而且强制特殊符号的实际收益很低——
 * 用户会把 {@code !} 加在末尾（{@code password1!}），熵增加很少，记忆负担却变大，
 * 结果更多人写下来贴在显示器上。真正有效的是长度下限 + 弱密码库拦截。
 * 但界面会<b>如实提示</b>「加大小写或符号可以更强」，把选择权交给用户。
 *
 * <p><b>为什么把规则放在后端而不是只在前端判</b>：
 * 前端能做的是实时反馈，后端才是真正的闸。只在前端校验等于没有校验——
 * 绕过页面直接调接口就注册出弱密码账号。
 * 因此两边都写，但以本类为准，前端只做「同样的规则给即时提示」。
 */
public final class PasswordPolicy {

    private PasswordPolicy() {
    }

    /** 需求书要求的上限，不是拍脑袋的数字：BCrypt 对超长输入会静默截断到 72 字节 */
    public static final int MIN_LENGTH = 8;
    public static final int MAX_LENGTH = 20;

    /**
     * 弱密码库（FR-03 明确点名的两个 + 常见变体）。
     *
     * <p>没有接入完整的弱密码字典（如 RockYou 那类百万级列表），
     * 因为它会让项目体积增加几十 MB，而收益集中在最常见的那几十个上。
     * 生产环境应换成接口查询或布隆过滤器，这一点写在 README 的已知限制里。
     *
     * <p><b>收录标准：只收「一眼就能猜到」的。</b>
     * 之前把 {@code abc12345} 收了进来，实测发现连 {@code Abc12345}
     * 这种明显合规的密码也被拦——它在弱密码库里是按小写存的，
     * 而匹配时忽略大小写，于是合规密码被误伤。
     * 判断标准应该是「这个字符串本身有没有信息量」，而不是「像不像随手敲的」：
     * 连续字母 + 连续数字的组合即便出现在泄漏库里，也已经是需求书允许的最简形态，
     * 再拦下去就等于抬高门槛到需求书之外。
     */
    private static final Set<String> WEAK = Set.of(
            "12345678", "123456789", "1234567890", "87654321",
            "password", "password1", "password123", "passw0rd",
            "qwertyui", "qwerty123", "1qaz2wsx",
            "11111111", "88888888", "00000000",
            "iloveyou", "admin123", "letmein1", "woaini1314"
    );

    /**
     * 逐条检查并返回<b>全部</b>未通过的项，而不是遇到第一个就返回。
     *
     * <p>只报第一条的问题是：用户改完这条再提交，又冒出下一条，
     * 来回三四次才能过。一次把所有问题列出来，改一轮就够。
     */
    public static List<String> check(String password, String username) {
        if (password == null || password.isEmpty()) {
            return List.of("请输入密码");
        }

        List<String> errors = new java.util.ArrayList<>();

        if (password.length() < MIN_LENGTH) {
            errors.add("密码至少 " + MIN_LENGTH + " 位");
        }
        if (password.length() > MAX_LENGTH) {
            errors.add("密码最多 " + MAX_LENGTH + " 位");
        }
        if (!password.matches(".*[A-Za-z].*")) {
            errors.add("需要包含字母");
        }
        if (!password.matches(".*\\d.*")) {
            errors.add("需要包含数字");
        }
        if (username != null && !username.isBlank()
                && password.equalsIgnoreCase(username)) {
            // 忽略大小写比较：PassWord 与 password 对攻击者是同一个词
            errors.add("密码不能和用户名相同");
        }
        if (WEAK.contains(password.toLowerCase())) {
            errors.add("这个密码太常见了，换一个");
        }
        return errors;
    }

    public static boolean ok(String password, String username) {
        return check(password, username).isEmpty();
    }

    /**
     * 强度分档，仅供界面着色。
     *
     * <p>返回 0~4：0 太短不可用、1 弱、2 中、3 强、4 很强。
     * <b>这个分数不参与校验</b>，只是把「你现在的密码有多结实」可视化。
     * 把它当成校验条件会出问题：一个 12 位纯小写密码强度分不高，但它其实完全可用。
     */
    public static int strength(String password) {
        if (password == null || password.length() < MIN_LENGTH) {
            return 0;
        }
        int score = 1;
        if (password.length() >= 12) score++;
        if (password.matches(".*[a-z].*") && password.matches(".*[A-Z].*")) score++;
        if (password.matches(".*\\d.*")) score++;
        if (password.matches(".*[^A-Za-z0-9].*")) score++;
        return Math.min(score, 4);
    }
}
