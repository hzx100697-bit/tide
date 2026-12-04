package com.tide.module.review.service;

import com.tide.module.review.vo.DashboardVO;

/** 仪表盘聚合（FR-40） */
public interface DashboardService {

    /** 默认 7 天：首页不该一打开就拉 90 天的数据 */
    DashboardVO dashboard(Long userId);

    /**
     * @param days 只接受 7 / 30 / 90，其他值回落 7。
     *             不报错是因为它只是展示范围，用户不会因为传错参数需要用不了首页
     */
    DashboardVO dashboard(Long userId, int days);
}
