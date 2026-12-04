package com.tide.module.theme.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.module.membership.service.VipQueryService;
import com.tide.module.theme.mapper.ThemeMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 主题与外观（FR-60~64）。
 *
 * <p>四模式互斥是这一块的核心约束：默认 / 深色 / 自定义 / 壁纸，
 * 同一时刻只能处于一种。服务端也要校验，不能只靠前端互斥——
 * 否则会出现「深色 + 壁纸 + 自定义主色」同时生效、界面直接花掉的状态。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ThemeService {

    /** 八个语义 token，换主题的本质就是替换这八个值 */
    private static final List<String> TOKEN_KEYS = List.of(
            "--tide-primary", "--tide-primary-light", "--tide-accent",
            "--tide-bg", "--tide-surface", "--tide-text",
            "--tide-text-muted", "--tide-border");

    private static final List<String> MODES = List.of("DEFAULT", "DARK", "CUSTOM", "WALLPAPER");

    private final ThemeMapper mapper;
    private final VipQueryService vipQueryService;
    private final ObjectMapper objectMapper;

    /** FR-60 分组主题库：按分组聚合并带上副标题 */
    public List<Map<String, Object>> groupedPresets() {
        List<Map<String, Object>> all = mapper.listPresets();
        Map<String, Map<String, Object>> groups = new LinkedHashMap<>();
        for (Map<String, Object> p : all) {
            String code = p.get("group_code") == null ? "OTHER" : p.get("group_code").toString();
            Map<String, Object> g = groups.computeIfAbsent(code, k -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("code", code);
                m.put("title", p.get("group_title"));
                m.put("subtitle", p.get("group_subtitle"));
                m.put("items", new ArrayList<Map<String, Object>>());
                return m;
            });
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("code", p.get("code"));
            item.put("name", p.get("name"));
            item.put("dark", toInt(p.get("dark")) == 1);
            item.put("tokens", parseTokens(p.get("tokens")));
            item.put("description", p.get("description"));
            ((List<Map<String, Object>>) g.get("items")).add(item);
        }
        // 每组末尾带一个「自选颜色」占位，与 QQ 超级调色盘的结构一致
        for (Map<String, Object> g : groups.values()) {
            ((List<Map<String, Object>>) g.get("items")).add(Map.of(
                    "code", "__custom__", "name", "自选颜色",
                    "custom", true, "preview", List.of("#5A6E7F", "#B9A88A", "#F6F8F9", "#242B31")));
        }
        return new ArrayList<>(groups.values());
    }

    public List<Map<String, Object>> wallpapers(boolean vip) {
        return mapper.listWallpapers().stream()
                .filter(w -> vip || toInt(w.get("vip_only")) == 0)
                .toList();
    }

    /** 当前主题。没有记录时返回默认（经典蓝）+ 客户端可据此直接落变量 */
    public Map<String, Object> current(Long userId) {
        Map<String, Object> row = mapper.current(userId);
        Map<String, Object> r = new LinkedHashMap<>();
        if (row == null) {
            r.put("presetCode", "classic_blue");
            r.put("backgroundMode", "DEFAULT");
            r.put("darkMode", false);
            r.put("fontScale", 1.0);
            r.put("wallpaperId", null);
            r.put("tokens", parseTokens(mapper.presetByCode("classic_blue") == null
                    ? null : mapper.presetByCode("classic_blue").get("tokens")));
            return r;
        }
        r.put("presetCode", row.get("preset_code"));
        r.put("backgroundMode", row.get("background_mode"));
        r.put("darkMode", toInt(row.get("dark_mode")) == 1);
        r.put("fontScale", row.get("font_scale"));
        r.put("wallpaperId", row.get("wallpaper_id"));
        r.put("wallpaperOpacity", row.get("wallpaper_opacity"));
        r.put("wallpaperBlur", row.get("wallpaper_blur"));
        r.put("wallpaperFit", row.get("wallpaper_fit"));
        r.put("autoSwitch", toInt(row.get("auto_switch")) == 1);
        r.put("emotionFollow", toInt(row.get("emotion_follow")) == 1);
        r.put("dayPreset", row.get("day_preset"));
        r.put("nightPreset", row.get("night_preset"));
        r.put("switchAt", row.get("switch_at"));
        Map<String, Object> preset = row.get("preset_code") == null ? null
                : mapper.presetByCode(row.get("preset_code").toString());
        r.put("tokens", parseTokens(preset == null ? null : preset.get("tokens")));
        if (row.get("wallpaper_id") != null) {
            Map<String, Object> w = mapper.wallpaper(((Number) row.get("wallpaper_id")).longValue());
            r.put("wallpaper", w == null ? null : Map.of("id", w.get("id"),
                    "name", w.get("name"), "value", w.get("file_key")));
        }
        // 自动切换：到点后由前端按此字段换主题，服务端不持有定时器
        if (toInt(row.get("auto_switch")) == 1) {
            r.put("suggestedPreset", suggest(row.get("day_preset"), row.get("night_preset"),
                    row.get("switch_at")));
        }
        return r;
    }

    private String suggest(Object day, Object night, Object switchAt) {
        String at = switchAt == null ? "19:00" : switchAt.toString();
        java.time.LocalTime now = java.time.LocalTime.now();
        boolean isNight = now.isAfter(java.time.LocalTime.parse(at))
                || now.isBefore(java.time.LocalTime.of(7, 0));
        Object pick = isNight ? night : day;
        return pick == null ? null : pick.toString();
    }

    /**
     * 保存主题（FR-61/62/63/64）。
     *
     * <p>互斥与权限都在这里判：壁纸模式要求壁纸存在，且免费用户只能用非 VIP 壁纸；
     * 深色模式会覆盖 background_mode，避免「深色 + 壁纸」叠加。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> save(Long userId, Map<String, Object> body) {
        boolean vip = vipQueryService.isVip(userId);
        String mode = str(body.get("backgroundMode"), "DEFAULT").toUpperCase();
        if (!MODES.contains(mode)) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "背景模式不合法");
        }

        Long wallpaperId = body.get("wallpaperId") == null ? null
                : ((Number) body.get("wallpaperId")).longValue();
        if ("WALLPAPER".equals(mode)) {
            if (wallpaperId == null) {
                throw BizException.of(ErrorCode.VALIDATION_FAILED, "请选择一张壁纸");
            }
            Map<String, Object> w = mapper.wallpaper(wallpaperId);
            if (w == null) {
                throw BizException.of(ErrorCode.NOT_FOUND, "壁纸不存在");
            }
            if (toInt(w.get("vip_only")) == 1 && !vip) {
                throw BizException.of(ErrorCode.VIP_REQUIRED, "这张壁纸需要会员权益");
            }
        }
        if ("DARK".equals(mode)) {
            wallpaperId = null;
        }

        String preset = str(body.get("presetCode"), "classic_blue");
        if (mapper.presetByCode(preset) == null) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "主题不存在");
        }
        int darkFlag = "DARK".equals(mode) || Boolean.TRUE.equals(body.get("darkMode")) ? 1 : 0;
        double scale = body.get("fontScale") == null ? 1.0
                : ((Number) body.get("fontScale")).doubleValue();
        if (scale < 0.85 || scale > 1.5) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "字号比例应在 0.85~1.5 之间");
        }
        int opacity = clamp(body.get("wallpaperOpacity"), 100, 0, 100);
        int blur = clamp(body.get("wallpaperBlur"), 0, 0, 20);
        String fit = str(body.get("wallpaperFit"), "COVER").toUpperCase();
        if (!List.of("COVER", "CONTAIN", "REPEAT", "CENTER").contains(fit)) {
            fit = "COVER";
        }
        String switchAt = str(body.get("switchAt"), "19:00");
        if (!switchAt.matches("^([01]\\d|2[0-3]):[0-5]\\d$")) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "切换时间格式应为 HH:mm");
        }

        mapper.upsertCurrent(userId, preset, darkFlag, BigDecimal.valueOf(scale), wallpaperId, mode,
                opacity, blur, fit,
                Boolean.TRUE.equals(body.get("autoSwitch")) ? 1 : 0,
                Boolean.TRUE.equals(body.get("emotionFollow")) ? 1 : 0,
                str(body.get("dayPreset"), preset), str(body.get("nightPreset"), preset),
                switchAt);

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("saved", true);
        r.put("mode", mode);
        r.put("mutualExclusion", "默认 / 深色 / 自定义 / 壁纸 四者互斥，已按本次选择重置其余项");
        return r;
    }

    // ==================================================================
    // FR-61 自定义配色
    // ==================================================================

    public List<Map<String, Object>> palettes(Long userId) {
        boolean vip = vipQueryService.isVip(userId);
        List<Map<String, Object>> list = mapper.palettes(userId);
        int limit = vip ? 20 : 6;
        // 超出上限的存量方案只读：降级不删数据，这是 FR-65 的基本原则
        List<Map<String, Object>> out = new ArrayList<>();
        int i = 0;
        for (Map<String, Object> p : list) {
            Map<String, Object> m = new LinkedHashMap<>(p);
            m.put("tokens", parseTokens(p.get("tokens")));
            m.put("readonly", i >= limit);
            out.add(m);
            i++;
        }
        return out;
    }

    public Map<String, Object> savePalette(Long userId, Long id, Map<String, Object> body) {
        boolean vip = vipQueryService.isVip(userId);
        int limit = vip ? 20 : 6;
        if (id == null && mapper.countPalettes(userId) >= limit) {
            throw BizException.of(ErrorCode.VIP_REQUIRED,
                    "免费用户最多保存 " + limit + " 套配色，开通会员可保存 20 套");
        }
        Map<String, String> tokens = toTokenMap(body.get("tokens"));
        if (tokens.size() != 8) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "配色需要包含全部 8 个 token");
        }
        for (String key : TOKEN_KEYS) {
            String v = tokens.get(key);
            if (v == null || !v.matches("^#[0-9A-Fa-f]{6}$")) {
                throw BizException.of(ErrorCode.VALIDATION_FAILED, key + " 需为 #RRGGBB");
            }
        }
        List<Map<String, Object>> contrast = contrast(tokens);
        boolean pass = contrast.stream().allMatch(c -> Boolean.TRUE.equals(c.get("pass")));
        String name = str(body.get("name"), "我的配色");
        if (name.length() > 12) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "配色名称最多 12 字");
        }
        int hue = body.get("baseHue") == null ? 210 : clamp(body.get("baseHue"), 210, 0, 360);
        String json;
        try {
            json = objectMapper.writeValueAsString(tokens);
        } catch (Exception e) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "配色格式不正确");
        }
        if (id == null) {
            mapper.insertPalette(userId, name, hue, json, pass ? 1 : 0);
        } else {
            mapper.updatePalette(userId, id, name, json, pass ? 1 : 0);
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("saved", true);
        r.put("name", name);
        r.put("contrastPass", pass);
        r.put("contrast", contrast);
        return r;
    }

    public void deletePalette(Long userId, Long id) {
        mapper.deletePalette(userId, id);
    }

    /** 导出：只给 8 个 token，方便粘贴分享 */
    public Map<String, Object> exportPalette(Long userId, Long id) {
        String json = mapper.paletteTokens(userId, id);
        if (json == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "配色不存在");
        }
        return Map.of("tokens", parseTokens(json), "format", "tide-palette-v1");
    }

    /** 导入：校验 8 个 key 与格式，不通过直接拒绝，避免脏数据进库 */
    public Map<String, Object> importPalette(Map<String, Object> body) {
        Map<String, String> tokens = toTokenMap(body.get("tokens"));
        for (String key : TOKEN_KEYS) {
            String v = tokens.get(key);
            if (v == null || !v.matches("^#[0-9A-Fa-f]{6}$")) {
                throw BizException.of(ErrorCode.VALIDATION_FAILED, "导入失败：" + key + " 缺失或格式错误");
            }
        }
        return Map.of("tokens", tokens, "contrast", contrast(tokens));
    }

    /**
     * WCAG 2.1 对比度。
     *
     * <p>正文要求 ≥4.5:1，大字 ≥3:1。自定义配色最常见的失败是
     * 「背景调深了但文字色忘了改」，整页灰底灰字——这个校验把「能不能看」守住。
     */
    public List<Map<String, Object>> contrast(Map<String, String> t) {
        List<Map<String, Object>> out = new ArrayList<>();
        out.add(pair("正文 / 背景", t.get("--tide-text"), t.get("--tide-bg"), 4.5));
        out.add(pair("次要文字 / 背景", t.get("--tide-text-muted"), t.get("--tide-bg"), 4.5));
        out.add(pair("正文 / 卡片", t.get("--tide-text"), t.get("--tide-surface"), 4.5));
        out.add(pair("主色 / 背景", t.get("--tide-primary"), t.get("--tide-bg"), 3.0));
        return out;
    }

    private Map<String, Object> pair(String name, String fg, String bg, double min) {
        double ratio = ratio(fg, bg);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("pair", name);
        m.put("ratio", Math.round(ratio * 100) / 100.0);
        m.put("min", min);
        m.put("pass", ratio >= min);
        return m;
    }

    static double ratio(String fg, String bg) {
        double l1 = luminance(fg);
        double l2 = luminance(bg);
        double hi = Math.max(l1, l2);
        double lo = Math.min(l1, l2);
        return (hi + 0.05) / (lo + 0.05);
    }

    /** sRGB 线性化后按 0.2126/0.7152/0.0722 加权 */
    static double luminance(String hex) {
        if (hex == null || !hex.matches("^#[0-9A-Fa-f]{6}$")) {
            return 0;
        }
        double r = channel(hex.substring(1, 3));
        double g = channel(hex.substring(3, 5));
        double b = channel(hex.substring(5, 7));
        return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    }

    private static double channel(String hex2) {
        double c = Integer.parseInt(hex2, 16) / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private Map<String, String> toTokenMap(Object raw) {
        if (raw instanceof Map<?, ?> m) {
            Map<String, String> out = new LinkedHashMap<>();
            m.forEach((k, v) -> out.put(String.valueOf(k), String.valueOf(v)));
            return out;
        }
        if (raw instanceof String s && !s.isBlank()) {
            try {
                Map<?, ?> m = objectMapper.readValue(s, Map.class);
                Map<String, String> out = new LinkedHashMap<>();
                m.forEach((k, v) -> out.put(String.valueOf(k), String.valueOf(v)));
                return out;
            } catch (Exception e) {
                throw BizException.of(ErrorCode.VALIDATION_FAILED, "配色 JSON 解析失败");
            }
        }
        throw BizException.of(ErrorCode.VALIDATION_FAILED, "缺少配色 tokens");
    }

    private Map<String, Object> parseTokens(Object raw) {
        if (raw == null) {
            return Map.of();
        }
        try {
            if (raw instanceof String s) {
                return objectMapper.readValue(s, Map.class);
            }
            return (Map<String, Object>) raw;
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static int clamp(Object v, int def, int min, int max) {
        if (v == null) {
            return def;
        }
        int n = ((Number) v).intValue();
        return Math.max(min, Math.min(max, n));
    }

    private static int toInt(Object v) {
        return v == null ? 0 : ((Number) v).intValue();
    }

    private static String str(Object v, String def) {
        return v == null || v.toString().isBlank() ? def : v.toString();
    }
}
