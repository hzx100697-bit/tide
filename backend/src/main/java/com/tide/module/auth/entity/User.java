package com.tide.module.auth.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户实体，对应 user 表。
 *
 * <p>注意：本类<b>不得直接返回前端</b>——含 passwordHash、deleted、version。
 * 返回前必须转成 UserVO（见 3.3 节 DTO/Entity/VO 三分）。
 */
@Data
public class User {

    private Long id;
    private String username;
    private String phone;
    private String passwordHash;
    private String nickname;
    private String avatarUrl;
    private String role;
    private String verifyStatus;
    private String ageGroup;
    private String status;
    /** FR-43 青少年模式：实名后按年龄自动置 1，用户不可自行关闭 */
    private Integer minorMode;
    /** FR-45 每日可用时长上限（分钟），家长可在 20~120 之间调整 */
    private Integer dailyLimitMin;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    private Integer deleted;
    private Integer version;
}
