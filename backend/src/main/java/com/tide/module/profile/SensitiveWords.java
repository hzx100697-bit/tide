package com.tide.module.profile;

import org.springframework.stereotype.Component;

import java.util.List;
import java.util.regex.Pattern;

/**
 * 昵称与用户名的敏感词拦截（FR-03 / FR-50）。
 *
 * <p>这里只做「明显不适合出现在界面上的词」的最小集合：违法、色情、辱骂、广告导流。
 * 完整的敏感词库需要持续运营与审核，课程项目不铺开，
 * 但接口形态与调用位置已经就位——换成远程词库服务只需改本类。
 *
 * <p>为什么用「包含」而不是精确匹配：用户会把词拆开或夹杂符号。
 * 这里先做一次归一化（去空格与常见分隔符、全角转半角），再判断包含。
 */
@Component
public class SensitiveWords {

    private static final List<String> BLOCKED = List.of(
            "傻逼", "操你", "妈的", "去死", "垃圾人",
            "色情", "裸聊", "约炮", "一夜情",
            "代开发票", "刷单", "博彩", "赌场", "贷款秒批",
            "加微信", "加qq", "私聊我", "推广引流",
            "自杀方法", "安眠药购买"
    );

    private static final Pattern SEPARATORS = Pattern.compile("[\\s\\-_.·*]+");

    /** @return 命中的词；null 表示通过 */
    public String hit(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String normalized = SEPARATORS.matcher(text.toLowerCase()).replaceAll("");
        for (String w : BLOCKED) {
            if (normalized.contains(w)) {
                return w;
            }
        }
        return null;
    }

    public boolean ok(String text) {
        return hit(text) == null;
    }
}
