package com.tide.module.record.service;

import com.tide.common.exception.BizException;
import com.tide.common.result.ErrorCode;
import com.tide.module.record.mapper.RecordExtraMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 记录板块补充服务：日历聚合（FR-11/18）、纪念日（FR-12）、
 * 睡眠日志与效率（FR-15/16）、快速打卡（FR-17）、附件（FR-14）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RecordExtraService {

    private static final int MAX_ATTACHMENTS = 9;
    private static final long MAX_FILE_BYTES = 5L * 1024 * 1024;
    private static final int MAX_VOICE_SECONDS = 60;

    private final RecordExtraMapper mapper;

    @Value("${tide.files.dir:./data/uploads}")
    private String filesDir;

    // ==================================================================
    // FR-11 日历视图 + FR-18 聚合统计
    // ==================================================================

    /**
     * 一次返回整月的日历数据。
     *
     * <p>为什么按月一次性返回而不是每天一个请求：一个月的格子最多 42 个，
     * 一次查询 + 一次合并，比 42 次往返快一个数量级；而且月度小结本来就要全月数据。
     */
    public Map<String, Object> calendar(Long userId, int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();

        Map<LocalDate, Map<String, Object>> days = new LinkedHashMap<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            Map<String, Object> cell = new LinkedHashMap<>();
            cell.put("date", d.toString());
            cell.put("moodScore", null);
            cell.put("moodHex", null);
            cell.put("moodName", null);
            cell.put("words", new ArrayList<String>());
            cell.put("hasDiary", false);
            cell.put("hasThought", false);
            cell.put("hasAssessment", false);
            cell.put("sleepEfficiency", null);
            cell.put("events", new ArrayList<Map<String, Object>>());
            days.put(d, cell);
        }

        for (Map<String, Object> row : mapper.moodByDay(userId, from, to)) {
            LocalDate d = toDate(row.get("d"));
            Map<String, Object> cell = days.get(d);
            if (cell == null) {
                continue;
            }
            cell.put("moodScore", round(row.get("avgScore")));
            cell.put("moodIntensity", round(row.get("avgIntensity")));
            cell.put("recordCount", row.get("cnt"));
            Object word = row.get("word");
            if (word != null) {
                ((List<String>) cell.get("words")).add(word.toString());
            }
        }

        // 同一天可能有多条色彩记录，倒序写入后第一天出现的即最新一条
        for (Map<String, Object> row : mapper.colorsByDay(userId, from, to)) {
            Map<String, Object> cell = days.get(toDate(row.get("d")));
            if (cell != null && cell.get("moodHex") == null) {
                cell.put("moodHex", row.get("hex"));
                cell.put("moodName", row.get("name"));
            }
        }

        mapper.diaryByDay(userId, from, to).forEach(r ->
                mark(days, toDate(r.get("d")), "hasDiary"));
        mapper.thoughtByDay(userId, from, to).forEach(r ->
                mark(days, toDate(r.get("d")), "hasThought"));
        mapper.assessmentByDay(userId, from, to).forEach(r ->
                mark(days, toDate(r.get("d")), "hasAssessment"));
        for (Map<String, Object> r : mapper.sleepByDay(userId, from, to)) {
            Map<String, Object> cell = days.get(toDate(r.get("d")));
            if (cell != null) {
                cell.put("sleepEfficiency", round(r.get("efficiency")));
            }
        }

        // 纪念日：本月命中 + 每年重复的命中也合并进来
        List<Map<String, Object>> events = mapper.selectEvents(userId);
        for (Map<String, Object> ev : events) {
            LocalDate base = toDate(ev.get("event_date"));
            boolean yearly = toInt(ev.get("repeat_yearly")) == 1;
            LocalDate hit = yearly
                    ? safeDate(year, toInt(month), base.getDayOfMonth())
                    : base;
            if (hit == null || hit.getYear() != year || hit.getMonthValue() != month) {
                continue;
            }
            Map<String, Object> cell = days.get(hit);
            if (cell != null) {
                ((List<Map<String, Object>>) cell.get("events")).add(Map.of(
                        "id", ev.get("id"),
                        "title", ev.get("title"),
                        "icon", ev.get("icon") == null ? "" : ev.get("icon"),
                        "color", ev.get("bg_color") == null ? "" : ev.get("bg_color")));
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("year", year);
        result.put("month", month);
        result.put("days", new ArrayList<>(days.values()));
        result.put("summary", monthlySummary(days.values(), userId, from, to));
        result.put("countdown", countdown(events));
        return result;
    }

    /**
     * 年视图（FR-11 视图切换）。
     *
     * <p>只做「每月一格」的聚合：12 个格子放不下每日色块，放了也看不清。
     * 用户点某个月再下钻到月视图，这是月/年两级粒度的合理分工。
     */
    public Map<String, Object> yearView(Long userId, int year) {
        LocalDate from = LocalDate.of(year, 1, 1);
        LocalDate to = LocalDate.of(year, 12, 31);
        double[] sum = new double[13];
        int[] cnt = new int[13];
        for (Map<String, Object> row : mapper.moodByDay(userId, from, to)) {
            int m = toDate(row.get("d")).getMonthValue();
            sum[m] += ((Number) row.get("avgScore")).doubleValue();
            cnt[m]++;
        }
        List<Map<String, Object>> months = new ArrayList<>();
        for (int m = 1; m <= 12; m++) {
            Map<String, Object> cell = new LinkedHashMap<>();
            cell.put("month", m);
            cell.put("recordDays", cnt[m]);
            cell.put("avgMood", cnt[m] == 0 ? null : Math.round(sum[m] / cnt[m] * 10) / 10.0);
            months.add(cell);
        }
        int total = 0;
        for (int m = 1; m <= 12; m++) {
            total += cnt[m];
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("year", year);
        r.put("months", months);
        r.put("recordDays", total);
        return r;
    }

    private Map<String, Object> monthlySummary(java.util.Collection<Map<String, Object>> days,
                                               Long userId, LocalDate from, LocalDate to) {
        int recordDays = 0;
        double sum = 0;
        int cnt = 0;
        Map<String, Object> best = null;
        Map<String, Object> worst = null;
        for (Map<String, Object> cell : days) {
            Object score = cell.get("moodScore");
            if (score == null) {
                continue;
            }
            recordDays++;
            sum += ((Number) score).doubleValue();
            cnt++;
            if (best == null || ((Number) score).doubleValue() > ((Number) best.get("moodScore")).doubleValue()) {
                best = cell;
            }
            if (worst == null || ((Number) score).doubleValue() < ((Number) worst.get("moodScore")).doubleValue()) {
                worst = cell;
            }
        }
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("recordDays", recordDays);
        s.put("avgMood", cnt == 0 ? null : Math.round(sum / cnt * 10) / 10.0);
        s.put("bestDay", best == null ? null : Map.of("date", best.get("date"),
                "score", best.get("moodScore")));
        s.put("worstDay", worst == null ? null : Map.of("date", worst.get("date"),
                "score", worst.get("moodScore")));
        s.put("streak", streak(userId));
        return s;
    }

    /** 连续记录天数：从今天往前数，遇到「没有任何记录」的一天即停 */
    public int streak(Long userId) {
        LocalDate today = LocalDate.now();
        // 今天还没记不算断：从昨天开始数，今天的记录加回来
        int count = 0;
        LocalDate cursor = today;
        if (!hasRecord(userId, cursor)) {
            cursor = cursor.minusDays(1);
        }
        while (hasRecord(userId, cursor)) {
            count++;
            cursor = cursor.minusDays(1);
            if (count > 3650) {
                break;
            }
        }
        return count;
    }

    private boolean hasRecord(Long userId, LocalDate date) {
        return !mapper.moodByDay(userId, date, date).isEmpty()
                || !mapper.diaryByDay(userId, date, date).isEmpty()
                || !mapper.thoughtByDay(userId, date, date).isEmpty()
                || !mapper.selectCheckins(userId, date, date).isEmpty();
    }

    // ==================================================================
    // FR-12 纪念日 + 倒计时
    // ==================================================================

    public List<Map<String, Object>> events(Long userId) {
        return mapper.selectEvents(userId);
    }

    public Map<String, Object> saveEvent(Long userId, Map<String, Object> body, Long id) {
        String title = str(body.get("title"));
        if (title == null || title.isBlank() || title.length() > 128) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "请填写纪念日标题（128 字以内）");
        }
        LocalDate date;
        try {
            date = LocalDate.parse(str(body.get("eventDate")));
        } catch (Exception e) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "日期格式应为 yyyy-MM-dd");
        }
        int repeat = Boolean.TRUE.equals(body.get("repeatYearly")) ? 1 : 0;
        Integer remind = body.get("remindDays") == null ? null : toInt(body.get("remindDays"));
        String icon = str(body.get("icon"));
        String color = str(body.get("bgColor"));
        if (color != null && !color.matches("^#[0-9A-Fa-f]{6}$")) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "底色应为 #RRGGBB");
        }
        if (id == null) {
            mapper.insertEvent(userId, "ANNIVERSARY", title, date, repeat, remind, icon, color,
                    str(body.get("note")));
        } else {
            mapper.updateEvent(userId, id, title, date, repeat, remind, icon, color,
                    str(body.get("note")));
        }
        return Map.of("saved", true, "countdown", countdown(mapper.selectEvents(userId)));
    }

    public void deleteEvent(Long userId, Long id) {
        if (mapper.deleteEvent(userId, id) == 0) {
            throw BizException.of(ErrorCode.NOT_FOUND, "纪念日不存在");
        }
    }

    /**
     * 倒计时：最近一个未到的 + 最近一个已过的。
     *
     * <p>2 月 29 日按「非闰年取 2 月 28 日」处理。这不是妥协而是通用做法：
     * 若按 3 月 1 日算，用户会觉得「我的纪念日被推迟了一天」；
     * 若直接跳过，则闰日纪念日在平年会彻底消失。
     */
    public Map<String, Object> countdown(List<Map<String, Object>> events) {
        LocalDate today = LocalDate.now();
        Map<String, Object> next = null;
        Map<String, Object> last = null;
        int nextDays = Integer.MAX_VALUE;
        int lastDays = Integer.MAX_VALUE;

        for (Map<String, Object> ev : events) {
            LocalDate base = toDate(ev.get("event_date"));
            boolean yearly = toInt(ev.get("repeat_yearly")) == 1;
            LocalDate occurrence = yearly ? nextOccurrence(base, today) : base;
            long diff = java.time.temporal.ChronoUnit.DAYS.between(today, occurrence);

            if (diff >= 0 && diff < nextDays) {
                nextDays = (int) diff;
                next = item(ev, occurrence, (int) diff, "还有");
            }
            if (diff < 0) {
                long passed = -diff;
                if (passed < lastDays) {
                    lastDays = (int) passed;
                    last = item(ev, occurrence, (int) passed, "已过");
                }
            }
        }
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("next", next);
        r.put("last", last);
        return r;
    }

    private Map<String, Object> item(Map<String, Object> ev, LocalDate date, int days, String prefix) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", ev.get("id"));
        m.put("title", ev.get("title"));
        m.put("date", date.toString());
        m.put("days", days);
        m.put("text", prefix + " " + days + " 天");
        return m;
    }

    /** 每年重复的下一次：今年同月日未过就用今年，否则明年；2/29 平年落到 2/28 */
    static LocalDate nextOccurrence(LocalDate base, LocalDate today) {
        LocalDate thisYear = safeDate(today.getYear(), base.getMonthValue(), base.getDayOfMonth());
        if (thisYear != null && !thisYear.isBefore(today)) {
            return thisYear;
        }
        return safeDate(today.getYear() + 1, base.getMonthValue(), base.getDayOfMonth());
    }

    private static LocalDate safeDate(int year, int month, int day) {
        int d = Math.min(day, YearMonth.of(year, month).lengthOfMonth());
        return LocalDate.of(year, month, d);
    }

    // ==================================================================
    // FR-15 / FR-16 睡眠
    // ==================================================================

    /**
     * 保存睡眠日志并派生指标。
     *
     * <p>入参用「上床 / 入睡 / 醒来」三个时刻，而不是让前端算好时长：
     * 派生逻辑必须只有一份，否则前端一套、报表一套，两边迟早对不上。
     */
    public Map<String, Object> saveSleep(Long userId, Map<String, Object> body) {
        LocalDate date;
        LocalDateTime bed, sleep, wake;
        try {
            date = LocalDate.parse(str(body.get("sleepDate")));
            bed = parseDateTime(body.get("bedTime"), date);
            sleep = parseDateTime(body.get("sleepTime"), date);
            wake = parseDateTime(body.get("wakeTime"), date);
        } catch (Exception e) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "请填写完整的日期与时间");
        }
        // 醒来时间早于上床时间：说明跨了午夜，例如 23:30 上床、07:00 醒来
        if (!wake.isAfter(bed)) {
            wake = wake.plusDays(1);
        }
        if (sleep.isBefore(bed)) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "入睡时间不能早于上床时间");
        }
        if (wake.isBefore(sleep)) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "醒来时间不能早于入睡时间");
        }
        long inBed = Duration.between(bed, wake).toMinutes();
        if (inBed <= 0 || inBed > 24 * 60) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "卧床时长应在 24 小时以内");
        }
        int awakenMin = body.get("awakenMin") == null ? 0 : Math.max(0, toInt(body.get("awakenMin")));
        int awakenCount = body.get("awakenCount") == null ? 0 : Math.max(0, toInt(body.get("awakenCount")));
        long actual = Duration.between(sleep, wake).toMinutes() - awakenMin;
        if (actual < 0) {
            actual = 0;
        }
        int latency = (int) Duration.between(bed, sleep).toMinutes();
        double efficiency = Math.round(actual * 1000.0 / inBed) / 10.0;

        mapper.upsertSleep(userId, date, bed, sleep, wake, (int) actual, awakenMin, latency,
                efficiency, body.get("quality") == null ? null : toInt(body.get("quality")),
                str(body.get("note")));

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("sleepDate", date.toString());
        r.put("inBedMin", inBed);
        r.put("actualSleepMin", actual);
        r.put("latencyMin", latency);
        r.put("efficiency", efficiency);
        r.put("level", efficiencyLevel(efficiency));
        r.put("awakenCount", awakenCount);
        r.put("advice", efficiency < 85 ? "低于 85% 属于睡眠效率不足。不必提早上床，先固定起床时间。" : null);
        return r;
    }

    /** FR-16 分级：≥85 正常；75~85 轻度不足；<75 明显不足 */
    static String efficiencyLevel(double efficiency) {
        if (efficiency >= 85) {
            return "NORMAL";
        }
        return efficiency >= 75 ? "MILD" : "POOR";
    }

    public Map<String, Object> sleepList(Long userId, int days) {
        LocalDate to = LocalDate.now();
        LocalDate from = to.minusDays(Math.max(1, Math.min(days, 90)) - 1);
        List<Map<String, Object>> rows = mapper.selectSleep(userId, from, to);
        List<Double> recent = mapper.recentEfficiency(userId, 14);

        // 连续 14 天 <85% 才提示，单日低不算——单日受很多偶然因素影响
        boolean lowStreak = recent.size() >= 14 && recent.stream().allMatch(e -> e != null && e < 85);
        Map<String, Object> r = new LinkedHashMap<>();
        r.put("from", from.toString());
        r.put("to", to.toString());
        r.put("items", rows);
        r.put("avgEfficiency", rows.isEmpty() ? null
                : Math.round(rows.stream().filter(x -> x.get("efficiency") != null)
                .mapToDouble(x -> ((Number) x.get("efficiency")).doubleValue()).average().orElse(0) * 10) / 10.0);
        r.put("lowStreak14", lowStreak);
        r.put("advice", lowStreak
                ? "连续 14 天睡眠效率低于 85%。建议咨询专业医生，本工具不做诊断。" : null);
        return r;
    }

    private LocalDateTime parseDateTime(Object v, LocalDate date) {
        String s = str(v);
        if (s == null || s.isBlank()) {
            throw new IllegalArgumentException("缺时间");
        }
        // 前端可能传完整 ISO，也可能只传 HH:mm
        if (s.length() <= 5) {
            return LocalDateTime.of(date, java.time.LocalTime.parse(s));
        }
        return LocalDateTime.parse(s.replace(" ", "T"));
    }

    // ==================================================================
    // FR-17 快速打卡
    // ==================================================================

    /**
     * 一键打卡：只收一个 1~10 的分数。
     *
     * <p>与 FR-09 主记录的关系是「补充」：同一天已有主记录时，
     * 打卡不会覆盖它，只记在 checkin_record 里，用于连续天数与轻量趋势。
     */
    public Map<String, Object> checkin(Long userId, Integer score, String note) {
        int s = score == null ? 5 : Math.max(1, Math.min(10, score));
        LocalDate today = LocalDate.now();
        mapper.upsertCheckin(userId, today, s);
        log.debug("快速打卡 userId={} score={}", userId, s);
        return Map.of("date", today.toString(), "moodScore", s, "streak", streak(userId),
                "note", note == null ? "" : note);
    }

    public List<Map<String, Object>> checkins(Long userId, int days) {
        LocalDate to = LocalDate.now();
        return mapper.selectCheckins(userId, to.minusDays(days - 1), to);
    }

    // ==================================================================
    // FR-14 附件
    // ==================================================================

    /**
     * 上传附件。
     *
     * <p>三道校验缺一不可：<b>大小</b>（防塞满磁盘）、<b>数量</b>（单条 ≤9）、
     * <b>真实文件头</b>（防改扩展名绕过）。只信 Content-Type 不够——
     * 那是浏览器说的，攻击者可以随便改。
     */
    public Map<String, Object> upload(Long userId, MultipartFile file, String ownerType,
                                      Long ownerId, Integer durationSec) {
        if (file == null || file.isEmpty()) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "请选择文件");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "单文件不能超过 5MB");
        }
        String type = ownerType == null ? "DIARY" : ownerType.toUpperCase();
        if (!"DIARY".equals(type) && !"THOUGHT".equals(type)) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "附件归属类型不合法");
        }
        if (ownerId == null || ownerId <= 0) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "缺少归属记录");
        }
        if (mapper.countAttachments(userId, type, ownerId) >= MAX_ATTACHMENTS) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "单条记录最多 9 个附件");
        }
        if (durationSec != null && durationSec > MAX_VOICE_SECONDS) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "语音不能超过 60 秒");
        }

        byte[] head = new byte[12];
        try (InputStream in = file.getInputStream()) {
            int n = in.readNBytes(head, 0, head.length);
            if (n < 4) {
                throw BizException.of(ErrorCode.VALIDATION_FAILED, "文件内容为空");
            }
        } catch (IOException e) {
            throw BizException.of(ErrorCode.INTERNAL_ERROR, "读取文件失败");
        }
        String mime = sniffMime(head, file.getContentType());
        if (mime == null) {
            throw BizException.of(ErrorCode.VALIDATION_FAILED, "仅支持 jpg/png/webp 图片或 mp3/webm 语音");
        }

        String ext = switch (mime) {
            case "image/jpeg" -> ".jpg";
            case "image/png" -> ".png";
            case "image/webp" -> ".webp";
            case "audio/mpeg" -> ".mp3";
            default -> ".webm";
        };
        // 路径随机化：不可枚举，也无法从外部猜出他人文件
        String key = "u" + userId + "/" + LocalDate.now() + "/" + UUID.randomUUID() + ext;
        Path path = Paths.get(filesDir).resolve(key);
        try {
            Files.createDirectories(path.getParent());
            file.transferTo(path.toAbsolutePath());
        } catch (IOException e) {
            log.error("附件落盘失败 userId={}", userId, e);
            throw BizException.of(ErrorCode.INTERNAL_ERROR, "保存文件失败");
        }

        mapper.insertAttachment("DIARY".equals(type) ? ownerId : null, userId, type, ownerId,
                file.getOriginalFilename(), key, file.getSize(), mime, durationSec);

        Map<String, Object> r = new LinkedHashMap<>();
        r.put("fileKey", key);
        r.put("mimeType", mime);
        r.put("size", file.getSize());
        r.put("url", "/api/v1/attachments/" + key);
        return r;
    }

    public List<Map<String, Object>> attachments(Long userId, String ownerType, Long ownerId) {
        return mapper.selectAttachments(userId, ownerType, ownerId);
    }

    public Path file(Long userId, Long id) {
        Map<String, Object> row = mapper.selectAttachment(userId, id);
        if (row == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "附件不存在");
        }
        Path p = Paths.get(filesDir).resolve((String) row.get("file_key"));
        if (!Files.exists(p)) {
            throw BizException.of(ErrorCode.NOT_FOUND, "文件已丢失");
        }
        return p;
    }

    public String mimeOf(Long userId, Long id) {
        Map<String, Object> row = mapper.selectAttachment(userId, id);
        return row == null ? "application/octet-stream" : (String) row.get("mime_type");
    }

    public void deleteAttachment(Long userId, Long id) {
        Map<String, Object> row = mapper.selectAttachment(userId, id);
        if (row == null) {
            throw BizException.of(ErrorCode.NOT_FOUND, "附件不存在");
        }
        mapper.deleteAttachment(userId, id);
        try {
            Files.deleteIfExists(Paths.get(filesDir).resolve((String) row.get("file_key")));
        } catch (IOException e) {
            // 记录已删，文件残留交给定时清理；不向用户报错
            log.warn("附件文件删除失败 key={}", row.get("file_key"));
        }
    }

    /** 文件头识别。返回 null 表示不在白名单内 */
    static String sniffMime(byte[] h, String declared) {
        if (h.length >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8) {
            return "image/jpeg";
        }
        if (h.length >= 8 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G') {
            return "image/png";
        }
        if (h.length >= 12 && h[0] == 'R' && h[1] == 'I' && h[2] == 'F' && h[3] == 'F'
                && h[8] == 'W' && h[9] == 'E' && h[10] == 'B' && h[11] == 'P') {
            return "image/webp";
        }
        if (h.length >= 3 && h[0] == 'I' && h[1] == 'D' && h[2] == '3') {
            return "audio/mpeg";
        }
        if (h.length >= 2 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xE0) == 0xE0) {
            return "audio/mpeg";
        }
        if (h.length >= 4 && (h[0] & 0xFF) == 0x1A && (h[1] & 0xFF) == 0x45
                && (h[2] & 0xFF) == 0xDF && (h[3] & 0xFF) == 0xA3) {
            return "audio/webm";
        }
        return null;
    }

    // ==================================================================
    // 工具
    // ==================================================================

    private static void mark(Map<LocalDate, Map<String, Object>> days, LocalDate d, String key) {
        Map<String, Object> cell = days.get(d);
        if (cell != null) {
            cell.put(key, true);
        }
    }

    private static LocalDate toDate(Object v) {
        if (v instanceof LocalDate ld) {
            return ld;
        }
        if (v instanceof java.sql.Date sd) {
            return sd.toLocalDate();
        }
        if (v instanceof java.time.LocalDateTime ldt) {
            return ldt.toLocalDate();
        }
        return LocalDate.parse(v.toString());
    }

    private static int toInt(Object v) {
        return v == null ? 0 : ((Number) v).intValue();
    }

    private static Double round(Object v) {
        return v == null ? null : Math.round(((Number) v).doubleValue() * 10) / 10.0;
    }

    private static String str(Object v) {
        return v == null ? null : v.toString();
    }
}
