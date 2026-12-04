package com.tide.module.record.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.module.record.service.RecordExtraService;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 记录板块接口：日历（FR-11/18）、纪念日（FR-12）、
 * 睡眠（FR-15/16）、打卡（FR-17）、附件（FR-14）。
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class RecordExtraController {

    private final RecordExtraService service;

    // ---------------- FR-11 / FR-18 ----------------

    @GetMapping("/calendar")
    public ApiResponse<Map<String, Object>> calendar(
            @RequestParam(required = false) Integer year,
            @RequestParam(required = false) Integer month,
            @RequestParam(defaultValue = "MONTH") String granularity) {
        LocalDate now = LocalDate.now();
        int y = year == null ? now.getYear() : year;
        int m = month == null ? now.getMonthValue() : month;
        if ("YEAR".equalsIgnoreCase(granularity)) {
            // 年视图：按月返回 12 个格子的聚合，前端只显示色带
            return ApiResponse.ok(service.yearView(UserContextHolder.requireUserId(), y));
        }
        return ApiResponse.ok(service.calendar(UserContextHolder.requireUserId(), y, m));
    }

    // ---------------- FR-12 ----------------

    @GetMapping("/anniversaries")
    public ApiResponse<Map<String, Object>> anniversaries() {
        Long uid = UserContextHolder.requireUserId();
        List<Map<String, Object>> list = service.events(uid);
        return ApiResponse.ok(Map.of("items", list, "countdown", service.countdown(list)));
    }

    @PostMapping("/anniversaries")
    public ApiResponse<Map<String, Object>> createAnniversary(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.saveEvent(UserContextHolder.requireUserId(), body, null));
    }

    @PutMapping("/anniversaries/{id}")
    public ApiResponse<Map<String, Object>> updateAnniversary(@PathVariable Long id,
                                                             @RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.saveEvent(UserContextHolder.requireUserId(), body, id));
    }

    @DeleteMapping("/anniversaries/{id}")
    public ApiResponse<Void> deleteAnniversary(@PathVariable Long id) {
        service.deleteEvent(UserContextHolder.requireUserId(), id);
        return ApiResponse.ok();
    }

    // ---------------- FR-15 / FR-16 ----------------

    @PostMapping("/sleep-logs")
    public ApiResponse<Map<String, Object>> saveSleep(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.saveSleep(UserContextHolder.requireUserId(), body));
    }

    @GetMapping("/sleep-logs")
    public ApiResponse<Map<String, Object>> sleepLogs(@RequestParam(defaultValue = "30") int days) {
        return ApiResponse.ok(service.sleepList(UserContextHolder.requireUserId(), days));
    }

    // ---------------- FR-17 ----------------

    @PostMapping("/checkins")
    public ApiResponse<Map<String, Object>> checkin(@RequestBody Map<String, Object> body) {
        Integer score = body.get("moodScore") == null ? null
                : ((Number) body.get("moodScore")).intValue();
        return ApiResponse.ok(service.checkin(UserContextHolder.requireUserId(), score,
                (String) body.get("note")));
    }

    @GetMapping("/checkins")
    public ApiResponse<List<Map<String, Object>>> checkins(@RequestParam(defaultValue = "30") int days) {
        return ApiResponse.ok(service.checkins(UserContextHolder.requireUserId(),
                Math.max(1, Math.min(days, 365))));
    }

    // ---------------- FR-14 ----------------

    @PostMapping("/attachments")
    public ApiResponse<Map<String, Object>> upload(
            @RequestParam("file") MultipartFile file,
            @RequestParam(defaultValue = "DIARY") String ownerType,
            @RequestParam Long ownerId,
            @RequestParam(required = false) Integer durationSec) {
        return ApiResponse.ok(service.upload(UserContextHolder.requireUserId(), file,
                ownerType, ownerId, durationSec));
    }

    @GetMapping("/attachments")
    public ApiResponse<List<Map<String, Object>>> attachments(
            @RequestParam(defaultValue = "DIARY") String ownerType,
            @RequestParam Long ownerId) {
        return ApiResponse.ok(service.attachments(UserContextHolder.requireUserId(),
                ownerType.toUpperCase(), ownerId));
    }

    /** 鉴权下载：attachment 查询条件里带 userId，别人的 id 直接 404 */
    @GetMapping("/attachments/{id}/content")
    public ResponseEntity<Resource> content(@PathVariable Long id) {
        Long uid = UserContextHolder.requireUserId();
        Path p = service.file(uid, id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CACHE_CONTROL, "private, max-age=3600")
                .contentType(MediaType.parseMediaType(service.mimeOf(uid, id)))
                .body(new FileSystemResource(p));
    }

    @DeleteMapping("/attachments/{id}")
    public ApiResponse<Void> deleteAttachment(@PathVariable Long id) {
        service.deleteAttachment(UserContextHolder.requireUserId(), id);
        return ApiResponse.ok();
    }
}
