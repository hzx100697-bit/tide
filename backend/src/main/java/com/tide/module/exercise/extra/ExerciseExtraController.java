package com.tide.module.exercise.extra;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** 行为激活（FR-22）、情景练习（FR-23）、安全计划（FR-39）。 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ExerciseExtraController {

    private final ExerciseExtraService service;

    // ---------------- FR-22 ----------------

    @GetMapping("/activities")
    public ApiResponse<Map<String, Object>> activities() {
        return ApiResponse.ok(service.activities(UserContextHolder.requireUserId()));
    }

    @PostMapping("/activities")
    public ApiResponse<Map<String, Object>> createActivity(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.createActivity(UserContextHolder.requireUserId(), body));
    }

    @PostMapping("/activities/{id}/complete")
    public ApiResponse<Void> complete(@PathVariable Long id,
                                      @RequestBody(required = false) Map<String, Object> body) {
        Integer moodAfter = body == null || body.get("moodAfter") == null ? null
                : ((Number) body.get("moodAfter")).intValue();
        service.completeActivity(UserContextHolder.requireUserId(), id, moodAfter);
        return ApiResponse.ok();
    }

    @PostMapping("/activities/{id}/undo")
    public ApiResponse<Void> undo(@PathVariable Long id) {
        service.undoActivity(UserContextHolder.requireUserId(), id);
        return ApiResponse.ok();
    }

    @DeleteMapping("/activities/{id}")
    public ApiResponse<Void> deleteActivity(@PathVariable Long id) {
        service.deleteActivity(UserContextHolder.requireUserId(), id);
        return ApiResponse.ok();
    }

    // ---------------- FR-23 ----------------

    @GetMapping("/scenarios")
    public ApiResponse<Map<String, Object>> scenarios() {
        return ApiResponse.ok(service.scenarios(UserContextHolder.requireUserId()));
    }

    @PostMapping("/scenarios")
    public ApiResponse<Map<String, Object>> createScenario(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.createScenario(UserContextHolder.requireUserId(), body));
    }

    @PostMapping("/scenarios/{id}/complete")
    public ApiResponse<Void> completeScenario(@PathVariable Long id,
                                              @RequestBody(required = false) Map<String, Object> body) {
        Integer anxiety = body == null || body.get("actualAnxiety") == null ? null
                : ((Number) body.get("actualAnxiety")).intValue();
        service.completeScenario(UserContextHolder.requireUserId(), id, anxiety);
        return ApiResponse.ok();
    }

    @DeleteMapping("/scenarios/{id}")
    public ApiResponse<Void> deleteScenario(@PathVariable Long id) {
        service.deleteScenario(UserContextHolder.requireUserId(), id);
        return ApiResponse.ok();
    }

    // ---------------- FR-39 ----------------

    @GetMapping("/safety-plan")
    public ApiResponse<Map<String, Object>> getPlan() {
        return ApiResponse.ok(service.safetyPlan(UserContextHolder.requireUserId()));
    }

    @PutMapping("/safety-plan")
    public ApiResponse<Map<String, Object>> savePlan(@RequestBody Map<String, Object> body) {
        return ApiResponse.ok(service.saveSafetyPlan(UserContextHolder.requireUserId(), body));
    }
}
