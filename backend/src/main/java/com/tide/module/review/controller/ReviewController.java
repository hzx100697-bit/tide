package com.tide.module.review.controller;

import com.tide.common.context.UserContextHolder;
import com.tide.common.result.ApiResponse;
import com.tide.module.review.service.DashboardService;
import com.tide.module.review.vo.DashboardVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仪表盘接口（FR-40），路径对齐设计书 A.10：{@code GET /review/dashboard}。
 *
 * <p>一次请求返回首页全部指标，而不是拆成五六个接口。
 * 首页一打开就要显示这些内容，拆开意味着五次往返、五个 loading 状态，
 * 而且它们的数据口径互相关联（比如连续天数与曲线用的是同一份日期集合），
 * 拆开后反而容易出现「曲线显示有记录、连续天数却是 0」这种自相矛盾。
 */
@RestController
@RequestMapping("/api/v1/review")
@RequiredArgsConstructor
public class ReviewController {

    private final DashboardService dashboardService;

    /**
     * @param days 7 / 30 / 90，其他值回落 7
     */
    @GetMapping("/dashboard")
    public ApiResponse<DashboardVO> dashboard(@RequestParam(defaultValue = "7") int days) {
        return ApiResponse.ok(
                dashboardService.dashboard(UserContextHolder.requireUserId(), days));
    }
}
